package net.ofatech.helixcore.domain.ports;

import java.util.List;
import java.util.UUID;
import net.ofatech.helixcore.domain.model.tribe.Camp;

public interface CampStore {

    List<Camp> load();

    boolean save(Camp camp);

    boolean delete(UUID id);
}
