package net.ofatech.helixcore.domain.model.kind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import net.ofatech.controlcore.domain.guard.DomainException;

/**
 * What a data pack, or code, wrote for a kind of an addon: the fields of its entry. It never changes, and two with
 * the same fields are equal. Asking for a field that is not there, or holds something else, throws a
 * {@link DomainException} that names the field; the methods with an {@code otherwise} do not mind a missing one.
 *
 * @param fields text, numbers, yes or no, lists and maps of these; every number is kept as a {@code Double}
 */
public record Values(Map<String, Object> fields) {

    public static final Values NONE = new Values(Map.of());

    public Values {
        fields = copy(fields);
    }

    /**
     * @param id the id of an addon's kind
     * @return the same id
     * @throws DomainException if it has no mod in front, as in {@code mymod:shockwave}
     */
    public static String kindId(String id) {
        int colon = id == null ? -1 : id.indexOf(':');
        if (colon < 1 || colon == id.length() - 1 || !id.equals(id.strip())) {
            throw new DomainException("a kind needs its mod in front, as in mymod:shockwave, not " + id);
        }
        return id;
    }

    public boolean has(String field) {
        return fields.containsKey(field);
    }

    public String text(String field) {
        return get(field, String.class, "text");
    }

    public String text(String field, String otherwise) {
        return has(field) ? text(field) : otherwise;
    }

    public double number(String field) {
        return get(field, Double.class, "a number");
    }

    public double number(String field, double otherwise) {
        return has(field) ? number(field) : otherwise;
    }

    /**
     * @return true if the field says yes; false if it says no or is not there
     */
    public boolean flag(String field) {
        return has(field) && get(field, Boolean.class, "true or false");
    }

    /**
     * @return the texts of a list; empty if the field is not there
     */
    public List<String> texts(String field) {
        List<String> texts = new ArrayList<>();
        for (Object one : list(field)) {
            texts.add(as(one, String.class, field, "a list of texts"));
        }
        return texts;
    }

    /**
     * @return the fields inside a field
     */
    public Values inside(String field) {
        return get(field, Values.class, "an object");
    }

    /**
     * @return the objects of a list; empty if the field is not there
     */
    public List<Values> each(String field) {
        List<Values> all = new ArrayList<>();
        for (Object one : list(field)) {
            all.add(as(one, Values.class, field, "a list of objects"));
        }
        return all;
    }

    private List<?> list(String field) {
        return has(field) ? get(field, List.class, "a list") : List.of();
    }

    private <T> T get(String field, Class<T> type, String what) {
        if (!has(field)) {
            throw new DomainException(field + " is missing");
        }
        return as(fields.get(field), type, field, what);
    }

    private static <T> T as(Object value, Class<T> type, String field, String what) {
        if (!type.isInstance(value)) {
            throw new DomainException(field + " must be " + what);
        }
        return type.cast(value);
    }

    private static Map<String, Object> copy(Map<String, ?> fields) {
        Map<String, Object> copy = new TreeMap<>();
        fields.forEach((field, value) -> copy.put(field, copy(field, value)));
        return Collections.unmodifiableMap(copy);
    }

    private static Object copy(String field, Object value) {
        return switch (value) {
            case String text -> text;
            case Boolean yes -> yes;
            case Number number -> number.doubleValue();
            case Values inside -> inside;
            case Map<?, ?> map -> {
                Map<String, Object> inside = new TreeMap<>();
                map.forEach((key, one) -> inside.put(String.valueOf(key), one));
                yield new Values(inside);
            }
            case List<?> list -> list.stream().map(one -> copy(field, one)).toList();
            case null -> throw new DomainException(field + " is empty");
            default ->
                throw new DomainException(field + " cannot hold a "
                        + value.getClass().getSimpleName().toLowerCase(Locale.ROOT));
        };
    }
}
