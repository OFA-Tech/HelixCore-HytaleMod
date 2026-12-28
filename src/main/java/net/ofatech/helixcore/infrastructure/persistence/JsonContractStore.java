package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.contract.Contract;
import net.ofatech.helixcore.domain.model.contract.ItemMove;
import net.ofatech.helixcore.domain.model.contract.SavedContracts;
import net.ofatech.helixcore.domain.ports.ContractStore;

/** Keeps the contracts in one JSON file in the mod's data folder. */
public final class JsonContractStore implements ContractStore {

    public static final SaveFormat FORMAT = SaveFormat.version(2).upgrade(1, old -> old);

    private static final Gson GSON = SavedJson.GSON;

    private final Save save;
    private final Path file;
    private final BiConsumer<String, Throwable> errors;
    /** What could not be read, by list. It is written back, so someone can still repair it. */
    private final Map<String, List<JsonElement>> damaged = new HashMap<>();

    private volatile int left;
    private boolean uncopied;
    private volatile String setAside = "";
    private boolean failureTold;
    private volatile boolean kept = true;
    private volatile boolean unread;
    // Set by load only, and read without the lock: a war is asked about while a write may be under way.
    private volatile List<JsonElement> deals = List.of();

    /**
     * @param save the saved contracts
     * @param file where they are kept
     * @param errors receives what could not be read or written
     */
    public JsonContractStore(Save save, Path file, BiConsumer<String, Throwable> errors) {
        this.save = save;
        this.file = file;
        this.errors = errors;
    }

    @Override
    public synchronized SavedContracts load() {
        damaged.clear();
        deals = List.of();
        left = 0;
        uncopied = false;
        setAside = "";
        // Empty also when ControlCore protects the save or moved it aside; it reports that itself.
        Optional<String> json = save.read();
        kept = switch (save.state()) {
            case NEWER, UPGRADE_FAILED, UNREADABLE -> false;
            default -> true;
        };
        unread = !kept || save.state() == Save.State.DAMAGED;
        if (save.state() == Save.State.DAMAGED) {
            // ControlCore names the copy it made itself; a mod is not told it.
            setAside = file.getFileName()
                    + " could not be read; ControlCore moved it aside and lists the copy with its damaged saves.";
        }
        if (json.isEmpty()) {
            return SavedContracts.EMPTY;
        }
        JsonArray contracts;
        JsonArray lists;
        JsonArray moves;
        long lastMove;
        try {
            JsonObject all = GSON.fromJson(json.get(), JsonObject.class);
            contracts = all.getAsJsonArray("contracts");
            if (contracts == null) {
                throw new JsonParseException("It has no list of contracts");
            }
            lists = all.has("lists") ? all.getAsJsonArray("lists") : new JsonArray();
            moves = all.has("moves") ? all.getAsJsonArray("moves") : new JsonArray();
            lastMove = all.has("lastMove") ? all.get("lastMove").getAsLong() : 0;
        } catch (RuntimeException e) {
            unread = true;
            Optional<Path> copy = SafeFile.keepBroken(file, e);
            uncopied = copy.isEmpty();
            setAside = SafeFile.said(file, copy);
            kept &= !uncopied;
            errors.accept("Could not read the contracts in " + file + "; starting with none", e);
            return SavedContracts.EMPTY;
        }
        SavedContracts loaded = new SavedContracts(
                read(contracts, "contracts", "contract", Contract.class),
                read(lists, "lists", "stack to collect", SavedContracts.Listed.class),
                read(moves, "moves", "item move", ItemMove.class),
                lastMove);
        deals = List.copyOf(damaged.getOrDefault("contracts", List.of()));
        left = damaged.values().stream().mapToInt(List::size).sum();
        return loaded;
    }

    private <T> List<T> read(JsonArray entries, String list, String one, Class<T> type) {
        return JsonEntries.each(
                entries,
                file,
                one,
                entry -> GSON.fromJson(entry, type),
                errors,
                (entry, cause) ->
                        damaged.computeIfAbsent(list, name -> new ArrayList<>()).add(entry));
    }

    private JsonArray written(String list, List<?> entries) {
        JsonArray all = new JsonArray();
        entries.forEach(entry -> all.add(GSON.toJsonTree(entry)));
        damaged.getOrDefault(list, List.of()).forEach(all::add);
        return all;
    }

    @Override
    public synchronized boolean save(SavedContracts contracts) {
        if (uncopied) {
            return false;
        }
        JsonObject all = new JsonObject();
        all.add("contracts", written("contracts", contracts.contracts()));
        all.add("lists", written("lists", contracts.lists()));
        all.add("moves", written("moves", contracts.moves()));
        all.addProperty("lastMove", contracts.lastMove());
        Result<Void> written = save.write(GSON.toJson(all));
        kept = written.isSuccess();
        // A failed save is tried again every few seconds, so it is reported once.
        if (!kept && !failureTold) {
            errors.accept(
                    "Could not save the contracts to " + file,
                    new IllegalStateException(written.error().code()));
        }
        failureTold = !kept;
        return kept;
    }

    @Override
    public String setAside() {
        return setAside;
    }

    @Override
    public int damaged() {
        return left;
    }

    @Override
    public boolean unread() {
        return unread;
    }

    @Override
    public boolean unread(Set<String> one, Set<String> other) {
        return unread || deals.stream().anyMatch(deal -> between(deal, one, other));
    }

    // A damaged deal stands between the groups it names; one that does not name them all may name anybody.
    private static boolean between(JsonElement deal, Set<String> one, Set<String> other) {
        List<String> ids = new ArrayList<>();
        try {
            JsonObject entry = deal.getAsJsonObject();
            for (var party : entry.getAsJsonObject("parties").entrySet()) {
                ids.add(party.getValue().getAsJsonObject().get("groupId").getAsString());
            }
            String target = entry.getAsJsonObject("offer").get("targetGroupId").getAsString();
            if (ids.size() < 2) {
                return true;
            }
            ids.add(target);
        } catch (RuntimeException e) {
            return true;
        }
        return ids.stream().anyMatch(one::contains) && ids.stream().anyMatch(other::contains);
    }

    @Override
    public boolean kept() {
        return kept;
    }
}
