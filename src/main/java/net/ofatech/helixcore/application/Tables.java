package net.ofatech.helixcore.application;

import net.ofatech.controlcore.api.AddonTable;
import net.ofatech.controlcore.domain.model.text.Text;

/** Opens the tables several mods add to; ControlCore's in the game. */
@FunctionalInterface
public interface Tables {

    <T> AddonTable<T> table(String id, Text name);
}
