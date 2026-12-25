package net.ofatech.helixcore.domain.ports;

import java.util.List;
import net.ofatech.helixcore.domain.model.action.ConstructBlock;

/** Keeps the conjured blocks still standing between runs of the server. */
public interface ConstructStore {

    List<ConstructBlock> load();

    void save(List<ConstructBlock> blocks);
}
