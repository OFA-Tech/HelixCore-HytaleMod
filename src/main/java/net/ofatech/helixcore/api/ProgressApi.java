package net.ofatech.helixcore.api;

import java.util.Collection;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.progress.Quest;
import net.ofatech.helixcore.domain.model.progress.Routine;
import net.ofatech.helixcore.domain.model.progress.SkillTree;

/**
 * Progression: skill trees bought with skill points, and quests counted by signals. Nothing a player earned is
 * ever taken back. Get it with {@link HelixCoreApi#progress()}.
 */
public interface ProgressApi {

    default void register(SkillTree tree) {
        register(HelixCoreApi.UNNAMED_MOD, 0, tree);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param tree what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, SkillTree tree);

    default void register(Quest quest) {
        register(HelixCoreApi.UNNAMED_MOD, 0, quest);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param quest what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Quest quest);

    /**
     * Makes a registered quest repeat by itself, as a daily quest does: every player gets it without asking, and
     * it starts over each period. A player who had not finished it pays the routine's penalty, and the signal
     * {@code quest-failed:<id>} fires.
     *
     * @param routine the quest, its period and its penalty
     */
    default void register(Routine routine) {
        register(HelixCoreApi.UNNAMED_MOD, 0, routine);
    }

    /**
     * The same, saying which mod registers it. {@link HelixCoreApi} says which mod's is used when several register
     * the same id.
     *
     * @param modId your mod's id
     * @param priority the higher one is used; 0 unless it is meant to replace another mod's
     * @param routine what to register
     * @return close it to take it out again
     */
    Subscription register(String modId, int priority, Routine routine);

    /**
     * @param player the player
     * @param points skill points to give; zero or less gives nothing
     */
    void addSkillPoints(PlayerId player, int points);

    /**
     * Buys a node of a skill tree for a player.
     *
     * @param player the player
     * @param treeId the tree's id
     * @param nodeId the node's id within the tree
     * @return the player's skills afterwards, or {@code Skills.UnknownTree} or an error of {@link SkillTree#buy}
     */
    Result<SkillTree.State> buy(PlayerId player, String treeId, String nodeId);

    /**
     * Sets items a node costs on top of its skill points and its energy price: a rare core for the last node of
     * a tree. They are taken from the inventory when a player buys it. A node that buys itself (a gate) asks
     * for no items.
     *
     * @param treeId the tree's id
     * @param nodeId the node's id within the tree
     * @param items the items one purchase takes; none to make it free of items again
     */
    default void price(
            String treeId, String nodeId, java.util.List<net.ofatech.helixcore.domain.model.ability.ItemCost> items) {}

    SkillTree.State skills(PlayerId player);

    /**
     * Takes back every node of a tree the player bought, with what the nodes gave, and returns the skill points
     * they cost. Energy prices are not returned. Gates that can still open do so again at once.
     *
     * @return how many skill points came back; zero for an unknown tree
     */
    int respec(PlayerId player, String treeId);

    /**
     * Shows a hidden node of a skill tree to a player, for good. Until then they neither see nor can buy it.
     *
     * @param player the player
     * @param treeId the tree
     * @param nodeId the hidden node; an unknown one is ignored
     */
    void reveal(PlayerId player, String treeId, String nodeId);

    /**
     * Starts a quest for a player: from then on signals count toward it. Starting it again changes nothing.
     *
     * @param player the player
     * @param questId the quest's id
     * @return the quest, or {@code Quests.Unknown}
     */
    Result<Quest> start(PlayerId player, String questId);

    /**
     * Tells HelixCore something happened, for quests that count it. HelixCore itself fires
     * {@code ability:<ability id>} when an ability is used and {@code combo:<combo id>} when a combo is completed.
     *
     * @param player who it happened to
     * @param signal what happened, for example {@code mymod:fed}
     * @param amount how many times; zero or less counts nothing
     */
    void signal(PlayerId player, String signal, int amount);

    /**
     * Claims a finished quest's reward: its skill points once, and what it gives for good.
     *
     * @param player the player
     * @param questId the quest's id
     * @return the quest, or {@code Quests.Unknown}, {@code Quests.NotDone} or {@code Quests.AlreadyClaimed}
     */
    Result<Quest> claim(PlayerId player, String questId);

    Quest.State quests(PlayerId player);

    /**
     * <p>A read-only copy of everything registered. It is the full registry and not what a player may see:
     * quests a player cannot start yet are in it.
     *
     * @return every registered quest
     */
    Collection<Quest> registeredQuests();

    /**
     * <p>A read-only copy of everything registered. It is the full registry and not what a player may see:
     * secret and locked nodes are in it.
     *
     * @return every registered skill tree
     */
    Collection<SkillTree> trees();
}
