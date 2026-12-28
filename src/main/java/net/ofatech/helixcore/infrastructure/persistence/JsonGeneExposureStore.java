package net.ofatech.helixcore.infrastructure.persistence;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.domain.model.genetics.GeneExposure;
import net.ofatech.helixcore.domain.ports.GeneExposureStore;

public final class JsonGeneExposureStore implements GeneExposureStore {

    private static final String KEY = "gene-exposure";
    private static final Gson GSON = SavedJson.GSON;

    private final PlayerValues data;

    public JsonGeneExposureStore(PlayerValues data) {
        this.data = data;
        data.uses(KEY);
    }

    @Override
    public GeneExposure load(PlayerId player) {
        Optional<String> json = data.get(player, KEY);
        if (json.isEmpty()) {
            return GeneExposure.NONE;
        }
        try {
            GeneExposure saved = GSON.fromJson(json.get(), GeneExposure.class);
            if (saved != null) {
                return saved;
            }
        } catch (JsonParseException e) {
            // Kept aside below.
        }
        data.keepBroken(player, KEY, json.get());
        return GeneExposure.NONE;
    }

    @Override
    public boolean save(PlayerId player, GeneExposure exposure) {
        return data.put(player, KEY, () -> GSON.toJson(exposure));
    }
}
