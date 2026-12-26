package net.ofatech.helixcore.domain.ports;

import java.util.Collection;
import net.ofatech.helixcore.domain.model.progress.Leveling;

/** Remembers what admins set attributes to give at their maximum. */
public interface MaximumStore {

    Collection<Leveling.Maximum> load();

    boolean save(Collection<Leveling.Maximum> maximums);
}
