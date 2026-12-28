package gg.modl.minecraft.core.selfupdate;

import java.nio.file.Path;

interface JarSwap {
    boolean appliedByTheServer();

    void requirePossible() throws SelfUpdateException;

    void place(Path source, String sha256) throws SelfUpdateException;

    void withdraw(String sha256);

    void removeLeftovers();
}
