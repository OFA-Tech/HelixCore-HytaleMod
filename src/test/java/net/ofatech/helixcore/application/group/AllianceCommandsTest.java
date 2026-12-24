package net.ofatech.helixcore.application.group;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.group.Group;
import net.ofatech.helixcore.domain.ports.GroupStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What the alliance commands act on and answer. */
class AllianceCommandsTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final PlayerId BO = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000002"));
    private static final PlayerId CY = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000003"));

    private GroupService groups;
    private AllianceCommands commands;
    private String anaParty;
    private String anaPack;
    private String boParty;
    private String boPack;

    @BeforeEach
    void start() {
        PowersApi powers = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> null);
        groups = new GroupService(
                TestTables.fresh(),
                new GroupStore() {
                    @Override
                    public Collection<Group> load() {
                        return List.of();
                    }

                    @Override
                    public void save(Collection<Group> all) {}
                },
                powers);
        groups.register(new Group.Type("pack", "Pack", 0, List.of("beta", "alpha"), true, true, 0));
        commands = new AllianceCommands(groups);
        anaParty = groups.create(ANA, "party", "Ana Party").value().id();
        anaPack = groups.create(ANA, "pack", "Ana Pack").value().id();
        boParty = groups.create(BO, "party", "Bo Party").value().id();
        boPack = groups.create(BO, "pack", "Bo Pack").value().id();
    }

    private Collection<String> allies(String group) {
        return groups.find(group).orElseThrow().allies();
    }

    @Test
    void anOfferGoesToTheMainGroupWhateverTheOtherPlayerSelected() {
        groups.select(BO, boPack);

        assertThat(commands.ally(ANA, BO, "Bo", ""))
                .isEqualTo("Offered an alliance from Ana Party to Bo Party. Its owner has to accept.");

        groups.select(BO, boParty);
        assertThat(commands.ally(BO, ANA, "Ana", "")).isEqualTo("Bo Party and Ana Party are allies now.");
        assertThat(allies(anaParty)).containsExactly(boParty);
        assertThat(allies(boPack)).isEmpty();
    }

    @Test
    void anotherGroupCanBeNamed() {
        groups.select(ANA, anaPack);
        assertThat(commands.ally(ANA, BO, "Bo", "bo pack"))
                .isEqualTo("Offered an alliance from Ana Pack to Bo Pack. Its owner has to accept.");

        groups.select(BO, boPack);
        assertThat(commands.ally(BO, ANA, "Ana", "Ana Pack")).isEqualTo("Bo Pack and Ana Pack are allies now.");
        assertThat(allies(anaPack)).containsExactly(boPack);
    }

    @Test
    void theOnlyOfferIsAcceptedWhicheverGroupItCameFrom() {
        groups.ally(ANA, anaPack, boParty);

        assertThat(commands.ally(BO, ANA, "Ana", "")).isEqualTo("Bo Party and Ana Pack are allies now.");
        assertThat(allies(boParty)).containsExactly(anaPack);
        assertThat(allies(anaParty)).isEmpty();
    }

    @Test
    void severalOffersAreListedAndNothingIsSent() {
        groups.ally(ANA, anaParty, boParty);
        groups.ally(ANA, anaPack, boParty);

        assertThat(commands.ally(BO, ANA, "Ana", ""))
                .isEqualTo("Ana offers Bo Party an alliance from several groups: Ana Party, Ana Pack. Add"
                        + " --group=<name> to choose one.");
        assertThat(allies(boParty)).isEmpty();

        assertThat(commands.ally(BO, ANA, "Ana", "ana pack")).isEqualTo("Bo Party and Ana Pack are allies now.");
        assertThat(allies(boParty)).containsExactly(anaPack);
    }

    @Test
    void offersToAnotherGroupOrFromAnotherPlayerDoNotCount() {
        String cyParty = groups.create(CY, "party", "Cy Party").value().id();
        groups.ally(ANA, anaPack, boPack);
        groups.ally(CY, cyParty, boParty);

        assertThat(commands.ally(BO, ANA, "Ana", ""))
                .isEqualTo("Offered an alliance from Bo Party to Ana Party. Its owner has to accept.");
        assertThat(allies(boParty)).isEmpty();
    }

    @Test
    void whoDoesNotOwnTheGroupLearnsOfNoOffers() {
        groups.invite(BO, boParty, CY);
        groups.accept(CY, boParty);
        groups.ally(ANA, anaParty, boParty);
        groups.ally(ANA, anaPack, boParty);

        assertThat(commands.ally(CY, ANA, "Ana", "")).isEqualTo("Only a group's owner can do that.");
    }

    @Test
    void endingAnAllianceFollowsTheSameRule() {
        groups.ally(ANA, anaParty, boParty);
        groups.ally(BO, boParty, anaParty);
        groups.ally(ANA, anaParty, boPack);
        groups.ally(BO, boPack, anaParty);
        groups.select(BO, boPack);

        assertThat(commands.unally(ANA, BO, "Bo", "")).isEqualTo("Ana Party and Bo Party are no longer allies.");
        assertThat(allies(anaParty)).containsExactly(boPack);
        assertThat(commands.unally(ANA, BO, "Bo", ""))
                .isEqualTo("Ana Party and Bo Party were not allies. An offer from Ana Party is taken back.");
        assertThat(commands.unally(ANA, BO, "Bo", "Bo Pack")).isEqualTo("Ana Party and Bo Pack are no longer allies.");
    }

    @Test
    void aGroupThatCannotBeMeantIsSaidSo() {
        assertThat(commands.ally(ANA, BO, "Bo", "Ana Pack")).isEqualTo("Bo is in no group called Ana Pack.");
        assertThat(commands.ally(ANA, CY, "Cy", "")).isEqualTo("Cy is in no group.");
        assertThat(commands.ally(CY, ANA, "Ana", "")).isEqualTo("Only a group's owner can do that.");
    }
}
