package gg.modl.backend.cli;

import gg.modl.backend.database.backup.DatabaseBackup;
import gg.modl.backend.database.sql.LockedDatabase;
import gg.modl.backend.instance.ProjectLinks;
import gg.modl.backend.log.service.AuditActor;
import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.UpdateProperties;
import gg.modl.backend.update.check.ReleaseLookup;
import gg.modl.backend.update.deployment.DeploymentDetector;
import gg.modl.backend.update.deployment.DeploymentProfile;
import gg.modl.backend.update.install.ArtifactDownloader;
import gg.modl.backend.update.install.InstallFailedException;
import gg.modl.backend.update.install.InstallPreflight;
import gg.modl.update.release.UpdateEligibility;
import gg.modl.backend.update.install.ReleasePreparation;
import gg.modl.backend.update.install.StagingProgress;
import gg.modl.backend.update.install.UnfinishedUpdateException;
import gg.modl.backend.update.install.UpdatePlanner;
import gg.modl.backend.update.install.UpdateStager;
import gg.modl.update.release.ArtifactFiles;
import gg.modl.update.release.ArtifactKind;
import gg.modl.update.release.ReleaseArtifact;
import gg.modl.update.release.ReleaseKeys;
import gg.modl.update.state.ReleaseTrust;
import gg.modl.update.release.ReleaseVerificationException;
import gg.modl.update.version.ReleaseVersion;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.state.UpdateFiles;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;

final class UpdateCommand implements CliCommand {
    static final String REQUESTED_BY = AuditActor.system().displayName();
    private static final String UPDATE_PREFIX = "modl.update";
    private static final String DEPLOYMENT_VARIABLE = "MODL_DEPLOYMENT";
    private static final String VERSION = "version";
    private static final String VERIFY = "verify";
    private static final String FILES = "files";
    private static final String CHECK = "check";
    private static final String PRERELEASE = "prerelease";

    private final ReleaseKeys keys;
    private final ReleaseBuild build;
    private final BooleanSupplier runsFromJar;

    UpdateCommand() {
        this(ReleaseKeys.bundled(), ReleaseBuild.current(), DeploymentDetector::runsFromJar);
    }

    UpdateCommand(ReleaseKeys keys, ReleaseBuild build, BooleanSupplier runsFromJar) {
        this.keys = keys;
        this.build = build;
        this.runsFromJar = runsFromJar;
    }

    @Override
    public String name() {
        return "update";
    }

    @Override
    public String usage() {
        return "update [--check] [--version <v>] [--prerelease] | update --verify <modl-release.json>"
            + " --files <dir>";
    }

    @Override
    public Set<String> options() {
        return Set.of(VERSION, VERIFY, FILES);
    }

    @Override
    public Set<String> flags() {
        return Set.of(CHECK, PRERELEASE);
    }

    @Override
    public void run(CliArguments arguments, CliContext context) throws Exception {
        UpdateFiles files = context.updateFiles();
        ReleaseTrust trust = ReleaseTrust.of(keys, files);
        if (arguments.optional(VERIFY).isPresent()) {
            verify(Path.of(arguments.required(VERIFY)), Path.of(arguments.required(FILES)), trust, context);
            return;
        }
        if (!trust.offersUpdates()) {
            throw new CliFailureException("This modl build carries no release keys, so it cannot check or install updates");
        }
        UpdateProperties properties = updateProperties(context);
        ReleaseLookup lookup = new ReleaseLookup(properties, build, trust, context.clock());
        Optional<SignedRelease> target = arguments.optional(VERSION).isPresent()
            ? Optional.of(lookup.exact(ReleaseVersion.parse(arguments.required(VERSION))))
            : lookup.newest(build.version(), arguments.flag(PRERELEASE));
        if (target.isEmpty() || !target.get().version().isNewerThan(build.version())) {
            context.out().println("modl " + build.version() + " is up to date");
            return;
        }
        SignedRelease release = target.get();
        DeploymentProfile profile = DeploymentDetector.forCommandLine(context.settings().variable(DEPLOYMENT_VARIABLE).orElse(null),
            context.settings().dataDirectory().root(), build.version(), trust.keys().keyIds(), runsFromJar.getAsBoolean());
        UpdatePlanner planner = UpdatePlanner.forThisRuntime(profile, build);
        UpdateEligibility installability = planner.installability(release);
        if (arguments.flag(CHECK)) {
            context.out().println("modl " + release.version() + " is available (this is modl " + build.version() + "): "
                + ProjectLinks.releasePage(release.version().toString()));
            if (!installability.installable()) {
                context.out().println(planner.howToUpdate(release));
            }
            return;
        }
        if (!installability.installable()) {
            throw new CliFailureException("modl " + release.version() + " cannot be installed by this command. "
                + planner.howToUpdate(release));
        }
        if (planner.requiresPluginUpdate(release)) {
            context.out().println("With modl " + release.version() + ", players cannot join until each Minecraft server has"
                + " downloaded the new version and restarted.");
            if (arguments.optional(VERSION).isEmpty()) {
                throw new CliFailureException("nothing was installed. To install modl " + release.version() + " anyway, run: "
                    + ModlCli.LAUNCHER + name() + " --" + VERSION + " " + release.version());
            }
        }
        try (LockedDatabase database = context.lockConfiguredDatabase()) {
            UpdateStager stager = new UpdateStager(profile, build, files, trust, new ArtifactDownloader(lookup.http(), properties),
                preflight(context, database), properties.backsUpBeforeUpdating(),
                (description, requestedBy) -> database.recordAuditEntry(Objects.requireNonNullElse(requestedBy, REQUESTED_BY), description,
                    context.clock().instant()),
                context.clock());
            stager.stage(release, REQUESTED_BY, ReleasePreparation.NONE, new PrintedProgress(context.out(), release.version()));
        } catch (InstallFailedException e) {
            throw new CliFailureException("modl " + release.version() + " was not installed: " + e.getMessage(), e);
        } catch (UnfinishedUpdateException e) {
            throw new CliFailureException(e.reason(), e);
        }
        context.out().println("Downloaded modl " + release.version() + ". Start modl as usual to finish the update; it backs up the"
            + " database first and returns to modl " + build.version() + " if the new version does not start.");
    }

    private static InstallPreflight preflight(CliContext context, LockedDatabase database) {
        return new InstallPreflight(context.settings().dataDirectory().backups(), () -> {
            DatabaseBackup backup = context.backupOf(database.source());
            return backup.requiredBytes(backup.preferredKind());
        }, () -> {
        });
    }

    private static void verify(Path envelope, Path directory, ReleaseTrust trust, CliContext context) throws IOException {
        SignedRelease release;
        try {
            release = trust.verify(Files.readAllBytes(envelope));
        } catch (ReleaseVerificationException e) {
            throw new CliFailureException(envelope + " does not verify: " + e.getMessage(), e);
        }
        for (ArtifactKind kind : ArtifactKind.values()) {
            Optional<ReleaseArtifact> artifact = release.manifest().artifact(kind);
            if (artifact.isPresent()) {
                ArtifactFiles.requireMatches(directory.resolve(artifact.get().file()), artifact.get());
            }
        }
        context.out().println("Verified modl " + release.version() + " signed with key " + String.join(", ", release.verifiedKeyIds()));
    }

    static UpdateProperties updateProperties(CliContext context) {
        return context.settings().bind(UPDATE_PREFIX, UpdateProperties.class).orElseGet(UpdateProperties::defaults);
    }

    private static final class PrintedProgress implements StagingProgress {
        private static final int STEP = 25;

        private final PrintStream out;
        private final ReleaseVersion version;
        private int printed = -1;

        PrintedProgress(PrintStream out, ReleaseVersion version) {
            this.out = out;
            this.version = version;
        }

        @Override
        public void downloaded(int percent) {
            int step = percent / STEP * STEP;
            if (step > printed) {
                printed = step;
                out.println("Downloading modl " + version + ": " + step + "%");
            }
        }

        @Override
        public void preparing() {
        }
    }
}
