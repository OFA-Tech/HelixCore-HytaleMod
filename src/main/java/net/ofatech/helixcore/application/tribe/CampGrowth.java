package net.ofatech.helixcore.application.tribe;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Bush;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.Growth;
import net.ofatech.helixcore.domain.model.tribe.Hut;
import net.ofatech.helixcore.domain.model.tribe.Member;
import net.ofatech.helixcore.domain.model.tribe.TribeRules;
import net.ofatech.helixcore.domain.ports.CampStore;
import net.ofatech.helixcore.domain.ports.Settlers;
import net.ofatech.helixcore.domain.ports.TribeGround;

/** A running camp on loaded land: it picks its food, gains members and becomes a village, then a town. */
public final class CampGrowth {

    private static final int WANDERER_RANGE = 16;

    private final CampStore camps;
    private final Settlers settlers;
    private final TribeGround ground;
    private final Lumber lumber;
    private final CampKinds kinds;
    private final CampLooks looks;
    private final Supplier<TribeRules> rules;
    private final Bush bush = Bush.BERRY;
    // The wait each camp had at its last try: it grows once a minute, so a refused try is not repeated every turn.
    private final Map<UUID, Duration> tried = new HashMap<>();

    // Whether a group may take one more creature.
    private volatile Predicate<String> room = group -> true;

    /** A befriended camp takes nobody new while its group has no room. */
    void room(Predicate<String> next) {
        room = next;
    }

    // Whether a village that is big enough may become a town.
    private volatile Predicate<Camp> towns = camp -> true;

    void towns(Predicate<Camp> next) {
        towns = next;
    }

    public CampGrowth(
            CampStore camps,
            Settlers settlers,
            TribeGround ground,
            Lumber lumber,
            CampKinds kinds,
            CampLooks looks,
            Supplier<TribeRules> rules) {
        this.camps = camps;
        this.settlers = settlers;
        this.ground = ground;
        this.lumber = lumber;
        this.kinds = kinds;
        this.looks = looks;
        this.rules = rules;
    }

    /** Remembers bushes seen on loaded land. */
    public Camp note(Camp camp, List<BlockSpot> seen) {
        List<BlockSpot> bushes = new ArrayList<>(camp.growth().bushes());
        for (BlockSpot at : seen) {
            if (bushes.size() < Growth.MOST_BUSHES && !bushes.contains(at)) {
                bushes.add(at);
            }
        }
        return bushes.equals(camp.growth().bushes())
                ? camp
                : camp.grown(camp.growth().noting(bushes));
    }

    /** Starts on a ripe bush, when the camp has less food than its next member costs. */
    public Optional<Camp> pick(Camp camp) {
        if (food(camp) >= camp.growth().memberCost()) {
            return Optional.empty();
        }
        for (BlockSpot at : camp.growth().bushes()) {
            if (ground.block(at).filter(bush.ripe()::equals).isPresent()
                    && !camp.placed().contains(at)
                    && !ground.block(new BlockSpot(at.world(), at.x(), at.y() - 1, at.z()))
                            .orElse("Tilled")
                            .contains("Tilled")) {
                return lumber.pick(camp, at, bush);
            }
        }
        return Optional.empty();
    }

    /** The camp after a new village or member; the same camp if there is neither. */
    public Camp grow(Camp camp) {
        TribeRules now = rules.get();
        if (!now.runs(camp)) {
            return camp;
        }
        long standing = camp.huts().stream().filter(Hut::finished).count();
        if (!camp.growth().village()
                && standing >= Growth.HUTS_FOR_VILLAGE
                && camp.members().size() >= Growth.MEMBERS_FOR_VILLAGE) {
            Camp village = camp.grown(camp.growth().toVillage());
            if (!camps.save(village)) {
                return camp;
            }
            camp = village;
        }
        if (!camp.growth().town()
                && standing >= Growth.HUTS_FOR_TOWN
                && camp.members().size() >= Growth.MEMBERS_FOR_TOWN
                && towns.test(camp)) {
            Camp town = camp.grown(camp.growth().toTown());
            if (!camps.save(town)) {
                return camp;
            }
            camp = town;
        }
        // Left by a restart while its record was being made.
        if (camp.growth().arriving() != null) {
            return arrive(camp, camp.growth().arriving(), Optional.empty());
        }
        Duration waited = camp.growth().sinceMember();
        if (waited.compareTo(Growth.BETWEEN_MEMBERS) < 0
                || food(camp) < camp.growth().memberCost()
                || camp.members().size() >= Math.min(now.membersFor(camp), beds(camp))
                || camp.tie() != null && !room.test(camp.tie().group())
                || waited.equals(tried.put(camp.id(), waited))) {
            return camp;
        }
        Optional<UUID> wanderer = settlers.wanderer(camp.centre(), looks.role(camp.race()), WANDERER_RANGE);
        UUID id = UUID.randomUUID();
        Camp expecting = camp.grown(camp.growth().expecting(id));
        return camps.save(expecting) ? arrive(expecting, id, wanderer) : camp;
    }

    // The camp names the newcomer, then its record is made, then it joins and the food is paid, in one write.
    private Camp arrive(Camp camp, UUID id, Optional<UUID> body) {
        boolean made = body.isPresent() ? settlers.settle(id, camp, body.get()) : settlers.settle(List.of(id), camp);
        if (!made) {
            Camp without = camp.grown(camp.growth().expecting(null));
            return camps.save(without) ? without : camp;
        }
        List<Member> members = new ArrayList<>(camp.members());
        String newcomer = kinds.ranks(camp.kind()).ranks().getFirst().id();
        members.add(new Member(id, newcomer, Duration.ZERO, Duration.ZERO, 0));
        Camp grown = camp.settled(members, camp.plants())
                .with(Map.of(bush.food(), -camp.growth().memberCost()))
                .grown(camp.growth().arrived());
        return camps.save(grown) ? grown : camp;
    }

    // A hut being rebuilt still houses what the old one did.
    private int beds(Camp camp) {
        return camp.huts().stream()
                .filter(hut -> hut.finished() || hut.was() != null)
                .mapToInt(hut -> looks.beds(camp.race(), hut.was() != null ? hut.was() : hut.prefab()))
                .sum();
    }

    public void forget(UUID camp) {
        tried.remove(camp);
    }

    private int food(Camp camp) {
        return camp.store().getOrDefault(bush.food(), 0);
    }
}
