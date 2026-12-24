package net.ofatech.helixcore.infrastructure.persistence;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Keeps what could not be read. Writing safely is ControlCore's part. */
public final class SafeFile {

    private SafeFile() {}

    /**
     * Copies a file that could not be read in full to {@code .broken} beside it, so the next save does not destroy it.
     *
     * @param file the file
     * @param problem what was wrong with it; told if the copy fails too
     */
    public static void keepBroken(Path file, Exception problem) {
        try {
            Files.copy(file, file.resolveSibling(file.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException copyFailed) {
            problem.addSuppressed(copyFailed);
        }
    }
}
