package net.ofatech.helixcore.application.group;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.Locks;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.group.Group;
import org.junit.jupiter.api.Test;

/** Powers reach abilities, effects and other mods' listeners, so none is given under the groups' lock. */
class GroupLocksTest {

    private static final PlayerId ANA = PlayerId.of(new UUID(0, 1));
    private static final PlayerId BO = PlayerId.of(new UUID(0, 2));
    private static final PlayerId CY = PlayerId.of(new UUID(0, 3));

    private final List<String> broken = new ArrayList<>();
    private int given;

    @Test
    void noChangeToAGroupGivesPowersUnderItsLock() {
        PowersApi powers = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> {
                    if (method.getName().equals("set")) {
                        given++;
                        Locks.note(broken, "powers.set of " + args[1]);
                    }
                    return null;
                });
        GroupService groups = new GroupService(TestTables.fresh(), new MemoryGroupStore(), powers);
        groups.load(ANA);
        groups.load(BO);
        groups.load(CY);
        groups.loners(List.of());

        String one = groups.create(ANA, "party", "One").value().id();
        groups.invite(ANA, one, BO).value();
        groups.accept(BO).value();
        groups.open(ANA, one, true).value();
        groups.request(CY, one).value();
        groups.answer(ANA, one, CY, true).value();
        groups.promote(ANA, one, BO, true);
        groups.hide(BO, one, true);
        groups.hide(BO, one, false);
        groups.main(BO, one);
        groups.mainByAdmin(BO, one);
        groups.transfer(ANA, one, BO).value();
        groups.kick(BO, one, CY, Duration.ZERO).value();
        groups.refresh();
        groups.tick();
        groups.leave(ANA, one).value();
        groups.disband(BO, one).value();
        groups.create(ANA, "party", "Two").value();
        groups.leave(ANA);

        groups.register(new Group.Type(
                "clan", "Clan", 0, List.of("member", "chief"), false, true, 0, 3, true, java.util.Map.of()));
        String red = groups.create(ANA, "clan", "Red").value().id();
        String blue = groups.create(BO, "clan", "Blue").value().id();
        groups.factions().invite(ANA, red, blue, "Pact").value();
        groups.factions().accept(BO, blue, red).value();
        groups.factions().leave(BO, blue).value();
        groups.war(ANA, red, blue).value();
        groups.tick();
        groups.endWarByAdmin(groups.wars().getFirst().id()).value();
        assertThat(given).isPositive();
        Locks.assertNone(broken);
    }
}
