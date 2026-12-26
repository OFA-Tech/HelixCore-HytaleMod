package net.ofatech.helixcore.api;

import java.util.List;

/**
 * Data packs: content written as JSON instead of Java. A pack can hold everything code can register except
 * abilities with their own code: its abilities are made of actions. Get it with {@link HelixCoreApi#packs()}.
 * At start HelixCore also loads the {@code HelixCore/packs} files of other mods, then every {@code .json} file in its
 * own {@code packs} folder. The format is described in
 * {@code wiki/Data-Packs.md}.
 */
public interface PacksApi {

    /**
     * Registers everything in a pack. Entries are independent: a wrong one is reported and the rest still load.
     *
     * @param name what to call the pack in problems, for example its file name
     * @param json the pack
     * @return one line per entry that could not be loaded; empty when the whole pack loaded
     */
    List<String> load(String name, String json);
}
