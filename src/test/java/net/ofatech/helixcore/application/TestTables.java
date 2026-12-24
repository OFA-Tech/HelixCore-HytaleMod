package net.ofatech.helixcore.application;

import net.ofatech.controlcore.application.clashes.ClashesService;

/** ControlCore's own tables; what it was not given is only used to log and to list clashes. */
public final class TestTables {

    private TestTables() {}

    public static Tables fresh() {
        return new ClashesService(null, null, null, null)::table;
    }
}
