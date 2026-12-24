package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.helixcore.domain.model.contract.Contract;
import net.ofatech.helixcore.domain.model.contract.SavedContracts;
import net.ofatech.helixcore.domain.ports.ContractStore;

/** Keeps the contracts in one JSON file in the mod's data folder. */
public final class JsonContractStore implements ContractStore {

    public static final SaveFormat FORMAT = SaveFormat.version(1);

    private static final Gson GSON = new Gson();

    private final Save save;
    private final Path file;
    private final BiConsumer<String, Throwable> errors;
    /** Contracts that could not be read. They are written back, so someone can still repair them. */
    private final List<JsonElement> damaged = new ArrayList<>();

    private boolean failureTold;
    private volatile boolean kept = true;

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
        // Empty also when ControlCore protects the save or moved it aside; it reports that itself.
        Optional<String> json = save.read();
        kept = switch (save.state()) {
            case NEWER, UPGRADE_FAILED, UNREADABLE -> false;
            default -> true;
        };
        if (json.isEmpty()) {
            return SavedContracts.EMPTY;
        }
        JsonArray contracts;
        try {
            contracts = GSON.fromJson(json.get(), JsonObject.class).getAsJsonArray("contracts");
            if (contracts == null) {
                throw new JsonParseException("It has no list of contracts");
            }
        } catch (RuntimeException e) {
            SafeFile.keepBroken(file, e);
            errors.accept("Could not read the contracts in " + file + "; starting with none", e);
            return SavedContracts.EMPTY;
        }
        return new SavedContracts(JsonEntries.each(
                contracts,
                file,
                "contract",
                entry -> GSON.fromJson(entry, Contract.class),
                errors,
                (entry, cause) -> damaged.add(entry)));
    }

    @Override
    public synchronized boolean save(SavedContracts contracts) {
        JsonArray list = new JsonArray();
        contracts.contracts().forEach(contract -> list.add(GSON.toJsonTree(contract)));
        damaged.forEach(list::add);
        JsonObject all = new JsonObject();
        all.add("contracts", list);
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
    public boolean kept() {
        return kept;
    }
}
