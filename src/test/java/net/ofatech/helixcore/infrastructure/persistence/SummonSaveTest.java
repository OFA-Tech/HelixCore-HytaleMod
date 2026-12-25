package net.ofatech.helixcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.util.UUID;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.summon.SummonService;
import net.ofatech.helixcore.domain.model.summon.Summon;
import net.ofatech.helixcore.domain.ports.Summoner;
import org.junit.jupiter.api.Test;

class SummonSaveTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    @Test
    void aSummonWhoseWriteTheSavesRefuseIsNotGiven() {
        TestSaves saves = new TestSaves();
        // Written by a newer HelixCore, so ControlCore protects it.
        SaveFormat newer = SaveFormat.version(2).upgrade(0, old -> old).upgrade(1, old -> old);
        assertThat(saves.player(ANA, "summons", newer).write("{}").isSuccess()).isTrue();
        saves.restart();
        SummonService summons = new SummonService(
                TestTables.fresh(),
                (Summoner) Proxy.newProxyInstance(
                        getClass().getClassLoader(), new Class<?>[] {Summoner.class}, (proxy, method, args) -> null),
                new JsonStateStore<>(saves.players(), "summons", Summon.State.class, Summon.State.EMPTY),
                (player, signal) -> {},
                Clock.systemUTC());
        summons.register("test", 0, new Summon("wolf", "Wolf", "Wolf", java.util.Optional.empty(), 1));

        assertThat(summons.give(ANA, "wolf").error().code()).isEqualTo("Summon.NotSaved");
        assertThat(summons.owned(ANA)).isEmpty();
    }
}
