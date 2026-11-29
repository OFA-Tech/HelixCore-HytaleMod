package net.ofatech.helixdemo;

import com.hypixel.hytale.server.core.plugin.JavaPlugin;
import com.hypixel.hytale.server.core.plugin.JavaPluginInit;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Level;
import javax.annotation.Nonnull;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.NotificationsApi;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.AbilitiesApi;
import net.ofatech.helixcore.api.HelixCoreApi;
import net.ofatech.helixcore.api.MovementApi;
import net.ofatech.helixcore.api.kit.FlightAbility;
import net.ofatech.helixcore.api.kit.GrappleAbility;
import net.ofatech.helixcore.api.kit.TransmitAbility;
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.ability.AbilityInstance;
import net.ofatech.helixcore.domain.model.ability.AbilityUse;
import net.ofatech.helixcore.domain.model.ability.Activation;
import net.ofatech.helixcore.domain.model.ability.Cost;
import net.ofatech.helixcore.domain.model.combo.Combo;
import net.ofatech.helixcore.domain.model.combo.ComboMatch;
import net.ofatech.helixcore.domain.model.combo.ComboStep;
import net.ofatech.helixcore.domain.model.genetics.Gene;
import net.ofatech.helixcore.domain.model.genetics.GeneTrigger;
import net.ofatech.helixcore.domain.model.genetics.Race;
import net.ofatech.helixcore.domain.model.genetics.Species;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Resource;
import net.ofatech.helixcore.domain.model.progress.Quest;
import net.ofatech.helixcore.domain.model.progress.SkillTree;

/**
 * Three abilities and one combo that only write to chat, so the engine can be tried without any art:
 *
 * <pre>
 * /hx-grant helixdemo:spark     5 mana, press
 * /hx-grant helixdemo:jolt      10 mana, press
 * /hx-grant helixdemo:ward      15 mana to turn on, toggle
 * /hx-slot 1 helixdemo:spark    then bind "Ability slot 1" in ControlCore's Keymaps tab
 * spark, spark, jolt            within 0.7 s each: Storm. Jolt 0.25 to 0.45 s after the second spark: perfect.
 *
 * /hx-race helixdemo:vampire    DNA of a vampire: Bite, a Blood energy, +20 health, and a dormant wolf gene
 * /hx-status  /hx-genome        species, traits, energies; the genes you know of
 * /hx-gene-reveal helixdemo:lycanthropy   then /hx-gene-express helixdemo:lycanthropy active: now a Hybrid
 * /hx-quest-start helixdemo:first-feeding   bite three times, /hx-quest-claim it for 3 skill points
 * /hx-buy helixdemo:blood vigor  then swift
 * /hx-grant helixdemo:hook      a grappling hook; helixdemo:web swings; helixdemo:flight flies (toggle)
 * /hx-grant helixdemo:turn      look at a player and use it: they get one of your vampirism alleles
 * </pre>
 */
public final class Main extends JavaPlugin {

    public Main(@Nonnull JavaPluginInit init) {
        super(init);
    }

    @Override
    protected void setup() {
        Optional<HelixCoreApi> helix = HelixCoreApi.find();
        if (helix.isEmpty()) {
            getLogger().at(Level.WARNING).log("HelixCore is off, so its demo has nothing to register.");
            return;
        }
        NotificationsApi chat = ControlCoreApi.get().notifications();
        AbilitiesApi abilities = helix.get().abilities();
        abilities.register(new Announced("helixdemo:spark", Activation.PRESS, 5, Duration.ofMillis(300), chat));
        abilities.register(new Announced("helixdemo:jolt", Activation.PRESS, 10, Duration.ofMillis(500), chat));
        abilities.register(new Announced("helixdemo:ward", Activation.TOGGLE, 15, Duration.ofSeconds(3), chat));
        abilities.register(new Announced("helixdemo:storm", Activation.PRESS, 0, Duration.ZERO, chat));
        Duration gap = Duration.ofMillis(700);
        abilities.register(new Combo(
                "helixdemo:storm-combo",
                List.of(
                        ComboStep.of("helixdemo:spark", gap),
                        ComboStep.of("helixdemo:spark", gap),
                        ComboStep.of("helixdemo:jolt", gap)
                                .perfectBetween(Duration.ofMillis(250), Duration.ofMillis(450))),
                "helixdemo:storm"));

        // A blood drinker: its own energy, a dormant wolf gene, a species per tag set, and a way to progress.
        HelixCoreApi api = helix.get();
        abilities.register(new Announced("helixdemo:bite", Activation.PRESS, 0, Duration.ofSeconds(1), chat) {
            @Override
            public void onUse(PlayerId player, AbilityUse use) {
                super.onUse(player, use);
                api.energies().add(player, "blood", 5);
            }
        });
        abilities.register(new Announced("helixdemo:howl", Activation.PRESS, 0, Duration.ofSeconds(5), chat));
        api.energies().register(new Resource("blood", "Blood", 20, 0));
        api.genetics()
                .register(Gene.of(
                        "helixdemo:vampirism",
                        new Gene.Allele(
                                "vampire",
                                1,
                                List.of(
                                        new Contribution.SpeciesTag("vampire"),
                                        new Contribution.EnergyAccess("blood"),
                                        new Contribution.AbilityGrant("helixdemo:bite"),
                                        new Contribution.TraitBonus("helixcore:max-health", 20),
                                        new Contribution.Look("eyes", "Red"))),
                        new Gene.Allele("none", 0, List.of())));
        api.genetics()
                .register(Gene.of(
                                "helixdemo:lycanthropy",
                                new Gene.Allele(
                                        "wolf",
                                        1,
                                        List.of(
                                                new Contribution.SpeciesTag("werewolf"),
                                                new Contribution.AbilityGrant("helixdemo:howl"),
                                                new Contribution.TraitBonus("helixcore:move-speed", 1.2))),
                                new Gene.Allele("none", 0, List.of()))
                        .startingDormant());
        // Kits: movement abilities that only need numbers. The turn passes vampirism to whoever you look at.
        abilities.register(GrappleAbility.pull("helixdemo:hook", api.movement(), 30, 28));
        abilities.register(GrappleAbility.swing("helixdemo:web", api.movement(), 40));
        abilities.register(
                new FlightAbility("helixdemo:flight", api.movement(), new MovementApi.Flight(2.5, true, 4, 12, "")));
        abilities.register(new TransmitAbility(
                "helixdemo:turn", api.movement(), api.genetics(), Set.of("helixdemo:vampirism"), 4));
        // The same kind of content, written as data: a form, two abilities made of actions, accessory slots.
        api.packs()
                .load("helixdemo", """
                        {
                          "forms": [{"id": "helixdemo:wolf", "name": "Wolf", "lasts": 60, "cooldown": 30, "gives": [
                            {"look": "model", "value": "Wolf"},
                            {"trait": "helixcore:move-speed", "value": 1.4},
                            {"trait": "helixcore:strength", "value": 0.5}
                          ]}],
                          "abilities": [
                            {"id": "helixdemo:shift", "name": "Wolf Form", "activation": "toggle", "cooldown": 5,
                              "onUse": [{"do": "enterForm", "form": "helixdemo:wolf"}],
                              "onOff": [{"do": "leaveForm"}]},
                            {"id": "helixdemo:arise", "name": "Arise", "cooldown": 2,
                              "onUse": [{"do": "capture"}, {"do": "summon", "summon": "helixdemo:shadow-wolf"}]},
                            {"id": "helixdemo:shockwave", "name": "Shockwave", "cooldown": 8,
                              "cost": {"energy": "mana", "amount": 20},
                              "onUse": [
                                {"do": "damage", "target": "around", "range": 5, "amount": 6},
                                {"do": "push", "target": "around", "range": 5, "speed": 12},
                                {"do": "launch", "up": 6}
                              ]}
                          ],
                          "leveling": {"maxLevel": 50, "baseXp": 100, "growth": 1.15, "attributePoints": 3, "skillPoints": 1,
                            "xp": {"kill": 20, "quest:helixdemo:daily": 150}},
                          "attributes": [
                            {"id": "helixdemo:strength", "name": "Strength", "max": 50,
                              "scales": [{"trait": "helixcore:strength", "perPoint": 0.02}]},
                            {"id": "helixdemo:agility", "name": "Agility", "max": 50,
                              "scales": [{"trait": "helixcore:move-speed", "base": 1, "perPoint": 0.01}]},
                            {"id": "helixdemo:vitality", "name": "Vitality", "max": 50,
                              "scales": [{"trait": "helixcore:max-health", "perPoint": 2}]}
                          ],
                          "ranks": [{"id": "helixdemo:rank-e", "name": "E", "minLevel": 1, "gives": [{"energy": "gold"}]},
                            {"id": "helixdemo:rank-d", "name": "D", "minLevel": 10},
                            {"id": "helixdemo:rank-s", "name": "S", "minLevel": 40,
                              "gives": [{"trait": "helixcore:max-health", "value": 40}]}],
                          "choices": [
                            {"group": "class", "id": "helixdemo:fighter", "name": "Fighter", "open": true,
                              "gives": [{"trait": "helixcore:strength", "value": 0.2}]},
                            {"group": "class", "id": "helixdemo:necromancer", "name": "Necromancer",
                              "gives": [{"ability": "helixdemo:arise"}]}
                          ],
                          "energies": [{"id": "gold", "name": "Gold", "max": 1000000, "startsEmpty": true}],
                          "quests": [{"id": "helixdemo:daily", "name": "Daily Training", "skillPoints": 0,
                            "tasks": [{"signal": "kill", "target": 5}]}],
                          "routines": [{"quest": "helixdemo:daily", "every": 86400,
                            "penalty": [{"do": "damage", "target": "self", "amount": 4}]}],
                          "offers": [{"id": "helixdemo:job-change", "name": "Job Change: Necromancer",
                            "price": {"energy": "gold", "amount": 100},
                            "gives": [{"do": "unlock", "choice": "helixdemo:necromancer"}]}],
                          "summons": [{"id": "helixdemo:shadow-wolf", "name": "Shadow Wolf", "role": "Wolf",
                            "capturedFrom": "Wolf", "max": 3}],
                          "slots": [
                            {"id": "ring", "name": "Ring", "count": 2},
                            {"id": "necklace", "name": "Necklace", "count": 1}
                          ]
                        }
                        """)
                .forEach(problem -> getLogger().at(Level.WARNING).log(problem));
        // Triggers: the wolf wakes at night; sunlight switches on a gene that makes fire hurt more.
        api.genetics()
                .register(Gene.of(
                                "helixdemo:sun-sickness",
                                new Gene.Allele(
                                        "sick",
                                        1,
                                        List.of(new Contribution.TraitBonus("helixcore:resistance-fire", -0.5))),
                                new Gene.Allele("none", 0, List.of()))
                        .startingDormant());
        api.genetics()
                .register(new GeneTrigger(
                        "helixdemo:lycanthropy", Gene.Expression.ACTIVE, GeneTrigger.Condition.atNight()));
        api.genetics()
                .register(new GeneTrigger(
                        "helixdemo:sun-sickness", Gene.Expression.ACTIVE, GeneTrigger.Condition.inSunlight()));
        api.genetics().register(new Species("helixdemo:vampire", "Vampire", Set.of("vampire")));
        api.genetics().register(new Species("helixdemo:werewolf", "Werewolf", Set.of("werewolf")));
        api.genetics().register(new Species("helixdemo:hybrid", "Hybrid", Set.of("vampire", "werewolf")));
        api.genetics()
                .register(new Race(
                        "helixdemo:human",
                        "Human",
                        Map.of(
                                "helixdemo:vampirism", new Race.Fixed("none", "none"),
                                "helixdemo:lycanthropy", new Race.Rolled(Map.of("wolf", 1, "none", 9)))));
        api.genetics()
                .register(new Race(
                        "helixdemo:vampire",
                        "Vampire",
                        Map.of(
                                "helixdemo:vampirism", new Race.Fixed("vampire", "vampire"),
                                "helixdemo:sun-sickness", new Race.Fixed("sick", "sick"),
                                "helixdemo:lycanthropy", new Race.Fixed("wolf", "none"))));
        api.progress()
                .register(new SkillTree(
                        "helixdemo:blood",
                        "Blood",
                        List.of(
                                new SkillTree.Node(
                                        "vigor",
                                        "Vigor",
                                        1,
                                        Set.of(),
                                        List.of(new Contribution.TraitBonus("helixcore:max-health", 10))),
                                new SkillTree.Node(
                                        "swift",
                                        "Swift",
                                        2,
                                        Set.of("vigor"),
                                        List.of(new Contribution.TraitBonus("helixcore:move-speed", 1.1))))));
        api.progress()
                .register(new Quest(
                        "helixdemo:first-feeding",
                        "First feeding",
                        List.of(new Quest.Task("ability:helixdemo:bite", 3)),
                        3,
                        List.of()));
    }

    /** An ability that says in chat what happened to it. */
    private static class Announced extends Ability {

        private final Optional<Cost> cost;
        private final Duration cooldown;
        private final NotificationsApi chat;

        Announced(String id, Activation activation, double mana, Duration cooldown, NotificationsApi chat) {
            super(id, activation);
            this.cost = mana > 0 ? Optional.of(new Cost("mana", mana)) : Optional.empty();
            this.cooldown = cooldown;
            this.chat = chat;
        }

        @Override
        public Optional<Cost> cost() {
            return cost;
        }

        @Override
        public Duration cooldown(AbilityInstance instance) {
            return cooldown;
        }

        @Override
        public double maxMastery() {
            return 100;
        }

        @Override
        public void onUse(PlayerId player, AbilityUse use) {
            chat.message(
                    player,
                    id() + ": " + use.kind() + ", mastery "
                            + (int) use.instance().mastery());
        }

        @Override
        public void onCombo(PlayerId player, ComboMatch match) {
            chat.title(
                    player,
                    match.perfect() ? "Perfect storm!" : "Storm!",
                    match.combo().id());
        }
    }
}
