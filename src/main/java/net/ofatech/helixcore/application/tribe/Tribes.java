package net.ofatech.helixcore.application.tribe;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.TribesApi;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.CampChange;
import net.ofatech.helixcore.domain.model.tribe.CampRule;
import net.ofatech.helixcore.domain.model.tribe.FoundingAnswer;
import net.ofatech.helixcore.domain.model.tribe.HutDesign;
import net.ofatech.helixcore.domain.model.tribe.Ranks;
import net.ofatech.helixcore.domain.model.tribe.TreeKind;

/** The camps as other mods see them. */
public final class Tribes implements TribesApi {

    private final CampKinds kinds;
    private final CampNews camps;
    private final CampDriver driver;
    private final CampAdmin admin;
    private final Founding founding;
    private final CampRules rules;
    private final CampLooks looks;
    private final CampTies ties;

    public Tribes(
            CampKinds kinds,
            CampNews camps,
            CampDriver driver,
            CampAdmin admin,
            Founding founding,
            CampRules rules,
            CampLooks looks,
            CampTies ties) {
        this.looks = looks;
        this.ties = ties;
        this.kinds = kinds;
        this.camps = camps;
        this.driver = driver;
        this.admin = admin;
        this.founding = founding;
        this.rules = rules;
    }

    @Override
    public Subscription register(String kind, Ranks ranks, List<TreeKind> trees) {
        return kinds.register(kind, ranks, trees);
    }

    @Override
    public Subscription replace(String kind, Ranks ranks, List<TreeKind> trees) {
        return kinds.replace(kind, ranks, trees);
    }

    @Override
    public Subscription register(String kind, Ranks ranks, List<TreeKind> trees, String race) {
        return kinds.register(kind, ranks, trees, race);
    }

    @Override
    public Subscription replace(String kind, Ranks ranks, List<TreeKind> trees, String race) {
        return kinds.replace(kind, ranks, trees, race);
    }

    @Override
    public boolean newLand(String kind, boolean found) {
        return kinds.newLand(kind, found);
    }

    @Override
    public Subscription registerPeople(String race, People people) {
        return kinds.registerPeople(race, people);
    }

    @Override
    public List<PeopleKind> peoples() {
        return kinds.peoples();
    }

    @Override
    public Subscription registerLook(String race, String role, String prefab, String from) {
        return looks.register(race, role, prefab, from);
    }

    @Override
    public Subscription registerHuts(String race, double learningSpeed, List<HutDesign> huts, String from) {
        return looks.learning(race, learningSpeed, huts, from);
    }

    @Override
    public Subscription registerHuts(String race, List<HutDesign> huts, String from) {
        return looks.learning(race, huts, from);
    }

    @Override
    public List<HutDesign> huts(String race) {
        return looks.designs(race);
    }

    @Override
    public Look look(String race) {
        return new Look(looks.role(race), looks.prefab(race));
    }

    @Override
    public List<Camp> camps() {
        return camps.load().stream()
                .filter(camp -> camp.state() != Camp.State.FOUNDING)
                .toList();
    }

    @Override
    public Optional<Camp> find(UUID camp) {
        return camps().stream().filter(found -> found.id().equals(camp)).findFirst();
    }

    @Override
    public Optional<Ranks> ranks(String kind) {
        return kinds.has(kind) ? Optional.of(kinds.ranks(kind)) : Optional.empty();
    }

    @Override
    public boolean found(String kind, String world, int x, int z, Consumer<FoundingAnswer> answer) {
        return kinds.has(kind) && founding.foundHere(kind, world, x, z, answer);
    }

    @Override
    public boolean stop(UUID camp) {
        return change(camp, admin::stop);
    }

    @Override
    public boolean start(UUID camp) {
        return change(camp, admin::start);
    }

    @Override
    public boolean remove(UUID camp) {
        return change(camp, found -> found.state() == Camp.State.REMOVING ? Optional.empty() : admin.remove(found));
    }

    @Override
    public boolean rank(UUID camp, UUID member, String rank) {
        return change(camp, found -> {
            if (!kinds.has(found.kind())
                    || found.members().stream().noneMatch(one -> one.id().equals(member))
                    || kinds.ranks(found.kind()).ranks().stream()
                            .noneMatch(one -> one.id().equals(rank))) {
                return Optional.empty();
            }
            Camp next = found.settled(kinds.ranks(found.kind()).set(found.members(), member, rank), found.plants());
            return camps.save(next) ? Optional.of(next) : Optional.empty();
        });
    }

    @Override
    public boolean befriend(PlayerId player, UUID camp) {
        return ties.befriend(player, camp);
    }

    @Override
    public boolean raid(PlayerId player, UUID camp) {
        return ties.raidCamp(player, camp);
    }

    @Override
    public boolean buyWood(PlayerId player, UUID camp) {
        return ties.buyWood(player, camp);
    }

    @Override
    public boolean part(PlayerId player, UUID camp) {
        return ties.part(player, camp);
    }

    @Override
    public boolean untie(UUID camp) {
        return change(camp, found -> {
            Camp next = found.tied(null);
            return found.tie() != null && camps.save(next) ? Optional.of(next) : Optional.empty();
        });
    }

    @Override
    public List<Neighbour> neighbours(PlayerId player, UUID camp) {
        return ties.neighbours(player, camp);
    }

    @Override
    public List<Camp> of(String group) {
        return ties.of(group);
    }

    @Override
    public Subscription onChange(Consumer<CampChange> listener) {
        return camps.onChange(listener);
    }

    @Override
    public Subscription rule(CampRule rule) {
        return rules.add(rule);
    }

    private boolean change(UUID camp, Function<Camp, Optional<Camp>> change) {
        return driver.change(camp, change).flatMap(done -> done).isPresent();
    }
}
