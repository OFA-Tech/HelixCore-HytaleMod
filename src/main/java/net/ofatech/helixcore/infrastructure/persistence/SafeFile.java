package net.ofatech.helixcore.infrastructure.persistence;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Writes a file beside the old one and moves it over, so a crash mid-write cannot leave half a file. */
public final class SafeFile {

    private SafeFile() {}

    /**
     * @param file the file to replace; its folder is made if missing
     * @param text all it will hold
     * @throws IOException if it could not be written; the old file is then as it was
     */
    public static void write(Path file, String text) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        Path next = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(next, text);
        Files.move(next, file, StandardCopyOption.REPLACE_EXISTING);
    }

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
