package net.ofatech.helixcore.application.genetics;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.helixcore.api.GeneticsApi;
import net.ofatech.helixcore.application.Refusals;

/** Who sired a player and whom they sired, in the reader's language. */
public final class LineageText {

    private LineageText() {}

    /**
     * @param known the names of the players the server knows
     * @param most how many of those sired are named before the rest are only counted
     * @return nothing if the player has no sire and sired no one
     */
    public static String of(
            PlayerId reader, PlayerId whose, GeneticsApi genetics, Supplier<Map<PlayerId, String>> known, int most) {
        Optional<PlayerId> sire = genetics.sire(whose);
        List<PlayerId> sired = genetics.sired(whose);
        if (sire.isEmpty() && sired.isEmpty()) {
            return "";
        }
        // Listing every player the server knows is only worth it when there is a name to show.
        Map<PlayerId, String> names = known.get();
        String unknown = Refusals.said(reader, Text.key("helixcore.lineage.unknown", "someone unknown"));
        String by = sire.map(id -> Refusals.said(
                        reader,
                        Text.key("helixcore.lineage.sired_by", "Sired by {name}.")
                                .with("name", names.getOrDefault(id, unknown))))
                .orElse("");
        List<String> children = sired.stream()
                .map(child -> names.getOrDefault(child, unknown))
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
        if (children.isEmpty()) {
            return by;
        }
        String listed = String.join(", ", children.subList(0, Math.min(most, children.size())));
        if (children.size() > most) {
            listed += " "
                    + Refusals.said(
                            reader,
                            Text.key("helixcore.lineage.more", "and {count} more")
                                    .with("count", children.size() - most));
        }
        String listedLine = Refusals.said(
                reader, Text.key("helixcore.lineage.sired", "Sired: {names}.").with("names", listed));
        return by.isEmpty() ? listedLine : by + " " + listedLine;
    }
}
