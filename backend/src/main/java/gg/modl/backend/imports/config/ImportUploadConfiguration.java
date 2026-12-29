package gg.modl.backend.imports.config;

import gg.modl.backend.imports.service.ImportFileIntake;
import gg.modl.backend.imports.service.ImportUploadFiles;
import gg.modl.backend.imports.service.ImportUploadReceiver;
import gg.modl.backend.infrastructure.disk.DiskSpaceFloor;
import java.nio.file.Path;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class ImportUploadConfiguration {

    @Bean
    ImportUploadFiles importUploadFiles(MigrationConfiguration migrationConfiguration) {
        return new ImportUploadFiles(Path.of(migrationConfiguration.getUploadDir()));
    }

    @Bean
    ImportUploadReceiver importUploadReceiver(ImportFileIntake intake, ImportUploadFiles files,
                                              MigrationConfiguration migrationConfiguration, Clock clock) {
        return new ImportUploadReceiver(intake, files, DiskSpaceFloor.DEFAULT, migrationConfiguration.maxUploadBytes(), clock);
    }
}
