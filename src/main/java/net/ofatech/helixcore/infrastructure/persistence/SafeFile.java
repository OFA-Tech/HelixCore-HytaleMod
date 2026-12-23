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
}
