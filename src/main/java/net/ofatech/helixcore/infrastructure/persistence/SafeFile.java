package net.ofatech.helixcore.infrastructure.persistence;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/** Keeps what could not be read. Writing safely is ControlCore's part. */
public final class SafeFile {

    private SafeFile() {}

    /**
     * Copies a file that could not be read in full to {@code .broken} beside it, so the next save does not destroy it.
     * Each file that could not be read gets a copy of its own; none is written over.
     *
     * @param file the file
     * @param problem what was wrong with it; told if the copy fails too
     * @return whether there is a copy of it now
     */
    public static Optional<Path> keepBroken(Path file, Exception problem) {
        try {
            for (int number = 1; ; number++) {
                Path copy = file.resolveSibling(file.getFileName() + ".broken" + (number == 1 ? "" : "-" + number));
                if (!Files.exists(copy)) {
                    Files.copy(file, copy);
                    return Optional.of(copy);
                }
                if (Files.mismatch(file, copy) == -1) {
                    return Optional.of(copy);
                }
            }
        } catch (IOException copyFailed) {
            problem.addSuppressed(copyFailed);
            return Optional.empty();
        }
    }

    /** What admins are told about a file that could not be read and was replaced by an empty one. */
    static String said(Path file, Optional<Path> copy) {
        return file.getFileName() + " could not be read"
                + copy.map(kept -> "; a copy of it is kept as " + kept.getFileName() + ".")
                        .orElse(" and no copy could be made; nothing is saved over it.");
    }
}
