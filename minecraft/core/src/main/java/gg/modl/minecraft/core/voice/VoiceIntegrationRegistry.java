package gg.modl.minecraft.core.voice;

import gg.modl.minecraft.core.util.PluginLogger;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public final class VoiceIntegrationRegistry {
    private final List<VoiceIntegration> integrations;
    private final PluginLogger logger;
    private final Map<VoicePluginType, Attached> attached = new EnumMap<>(VoicePluginType.class);
    private final Map<VoicePluginType, String> failed = new EnumMap<>(VoicePluginType.class);
    private final Map<VoicePluginType, String> pending = new EnumMap<>(VoicePluginType.class);
    private final Map<VoicePluginType, String> installed = new EnumMap<>(VoicePluginType.class);
    private @Nullable VoiceHost host;

    public VoiceIntegrationRegistry(List<VoiceIntegration> integrations, PluginLogger logger) {
        this.integrations = Collections.unmodifiableList(new ArrayList<>(integrations));
        this.logger = logger;
    }

    public synchronized boolean enable(VoiceHost next) {
        detachAll();
        host = next;
        return refresh();
    }

    public synchronized void disable() {
        host = null;
        detachAll();
    }

    public synchronized boolean refresh() {
        boolean changed = false;
        VoiceHost current = host;
        for (VoiceIntegration integration : integrations) {
            String version = installedVersion(integration);
            VoicePluginType type = integration.type();
            String previous = version == null ? installed.remove(type) : installed.put(type, version);
            changed |= !Objects.equals(previous, version);
            Attached existing = attached.get(type);
            if (existing != null && !existing.version.equals(version)) {
                attached.remove(type);
                detach(existing);
                changed = true;
            }
            if (version == null) {
                changed |= failed.remove(type) != null;
                pending.remove(type);
                continue;
            }
            if (current != null && !attached.containsKey(type) && !version.equals(failed.get(type))) {
                changed |= attach(integration, version, current);
            }
        }
        return changed;
    }

    public synchronized boolean retryPending() {
        VoiceHost current = host;
        if (current == null || pending.isEmpty()) return false;
        boolean changed = false;
        for (VoiceIntegration integration : integrations) {
            String waiting = pending.get(integration.type());
            if (waiting != null && !attached.containsKey(integration.type())) changed |= attach(integration, waiting, current);
        }
        return changed;
    }

    public synchronized boolean announceReady() {
        boolean announced = false;
        for (Attached running : attached.values()) {
            if (running.announced) continue;
            Set<VoiceCapability> capabilities = currentCapabilities(running);
            if (capabilities.isEmpty()) continue;
            running.announced = true;
            logger.info(attachedLine(running.plugin, capabilities));
            announced = true;
        }
        return announced;
    }

    public synchronized boolean needsWatching() {
        return !pending.isEmpty() || !attached.isEmpty();
    }

    public synchronized VoiceStatus status() {
        List<DetectedVoicePlugin> detected = new ArrayList<>();
        Set<VoiceCapability> capabilities = EnumSet.noneOf(VoiceCapability.class);
        for (VoiceIntegration integration : integrations) {
            String version = installed.get(integration.type());
            if (version != null) detected.add(new DetectedVoicePlugin(integration.type(), version));
        }
        DetectedVoicePlugin capturing = null;
        for (Attached running : attached.values()) {
            Set<VoiceCapability> current = currentCapabilities(running);
            capabilities.addAll(current);
            if (capturing == null && current.contains(VoiceCapability.CAPTURE)) capturing = running.plugin;
        }
        return new VoiceStatus(detected, capabilities.contains(VoiceCapability.MUTE),
                capabilities.contains(VoiceCapability.NATIVE_MUTE_INDICATOR), capturing);
    }

    static String attachedLine(DetectedVoicePlugin plugin, Set<VoiceCapability> capabilities) {
        List<String> announced = new ArrayList<>();
        for (VoiceCapability capability : capabilities) {
            String name = capability.consoleName();
            if (name != null) announced.add(name);
        }
        String line = "Voice chat integration: " + plugin.describe();
        return announced.isEmpty() ? line : line + " (" + String.join(", ", announced) + ")";
    }

    static String failedLine(DetectedVoicePlugin plugin, String reason) {
        return "Voice chat integration failed: " + plugin.describe() + " is not supported (" + reason + ").";
    }

    private boolean attach(VoiceIntegration integration, String version, VoiceHost current) {
        DetectedVoicePlugin plugin = new DetectedVoicePlugin(integration.type(), version);
        try {
            VoiceAttachment attachment = integration.attach(current);
            attached.put(integration.type(), new Attached(version, plugin, attachment));
            failed.remove(integration.type());
            pending.remove(integration.type());
            announceReady();
            return true;
        } catch (VoiceIntegrationNotReady waiting) {
            if (!version.equals(pending.put(integration.type(), version))) {
                logger.debug("[voice] " + plugin.describe() + " is not ready for modl yet: " + waiting.getMessage());
            }
            return false;
        } catch (RuntimeException | LinkageError failure) {
            pending.remove(integration.type());
            failed.put(integration.type(), version);
            logger.warning(failedLine(plugin, reasonOf(failure)));
            logger.debug("[voice] " + plugin.describe() + " attach failure: " + failure);
            return true;
        }
    }

    private static String reasonOf(Throwable failure) {
        if (failure instanceof VoiceIntegrationUnsupported) return String.valueOf(failure.getMessage());
        if (failure instanceof LinkageError) return "its API does not match the one modl was built against";
        String message = failure.getMessage();
        return message == null || message.isEmpty() ? failure.getClass().getSimpleName() : message;
    }

    private void detachAll() {
        for (Attached running : attached.values()) detach(running);
        attached.clear();
        failed.clear();
        pending.clear();
    }

    private void detach(Attached running) {
        try {
            running.attachment.detach();
        } catch (RuntimeException | LinkageError failure) {
            logger.warning("[voice] Could not detach a voice chat integration: " + failure.getMessage());
        }
    }

    private Set<VoiceCapability> currentCapabilities(Attached running) {
        try {
            return running.attachment.capabilities();
        } catch (RuntimeException | LinkageError failure) {
            logger.debug("[voice] Could not read the capabilities of a voice chat integration: " + failure);
            return EnumSet.noneOf(VoiceCapability.class);
        }
    }

    private static @Nullable String installedVersion(VoiceIntegration integration) {
        try {
            return integration.installedVersion();
        } catch (RuntimeException | LinkageError absent) {
            return null;
        }
    }

    private static final class Attached {
        private final String version;
        private final DetectedVoicePlugin plugin;
        private final VoiceAttachment attachment;
        private boolean announced;

        private Attached(String version, DetectedVoicePlugin plugin, VoiceAttachment attachment) {
            this.version = version;
            this.plugin = plugin;
            this.attachment = attachment;
        }
    }
}
