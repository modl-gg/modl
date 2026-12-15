package gg.modl.backend.update.launcher;

import gg.modl.backend.update.deployment.LauncherProtocol;
import org.springframework.context.ConfigurableApplicationContext;

public final class UpdateRestart {
    private UpdateRestart() {
    }

    public static void restartForUpdate(ConfigurableApplicationContext context) {
        exit(context, LauncherProtocol.RESTART_FOR_UPDATE_EXIT_CODE, "modl-update-restart");
    }

    public static void restart(ConfigurableApplicationContext context) {
        exit(context, LauncherProtocol.RESTART_EXIT_CODE, "modl-restart");
    }

    private static void exit(ConfigurableApplicationContext context, int code, String threadName) {
        Thread exit = new Thread(() -> {
            context.close();
            System.exit(code);
        }, threadName);
        exit.setDaemon(false);
        exit.start();
    }
}
