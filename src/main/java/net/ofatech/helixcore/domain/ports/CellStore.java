package net.ofatech.helixcore.domain.ports;

import java.util.Optional;
import net.ofatech.helixcore.domain.model.tribe.Cells;

public interface CellStore {

    /** Empty when the file is there and cannot be read, which stops all founding. */
    Optional<Cells> load();

    boolean save(Cells cells);
}
