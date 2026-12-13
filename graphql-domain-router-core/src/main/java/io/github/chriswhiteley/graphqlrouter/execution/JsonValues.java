package io.github.chriswhiteley.graphqlrouter.execution;
import java.util.*;
/** Immutable JSON-shaped values, preserving explicit nulls in variables and GraphQL data. */
public final class JsonValues {
    private JsonValues() {}
    @SuppressWarnings("unchecked")
    public static Map<String, Object> map(Map<String, Object> value) {
        return value == null ? Map.of() : (Map<String, Object>) copy(value);
    }
    private static Object copy(Object value) {
        if (value == null || value instanceof String || value instanceof Boolean) return value;
        if (value instanceof Number number) {
            if (!(number instanceof Byte || number instanceof Short || number instanceof Integer || number instanceof Long
                    || number instanceof Float || number instanceof Double || number instanceof java.math.BigInteger
                    || number instanceof java.math.BigDecimal)) throw new IllegalArgumentException("Expected an immutable JSON number");
            if ((number instanceof Double && !Double.isFinite(number.doubleValue()))
                    || (number instanceof Float && !Float.isFinite(number.floatValue())))
                throw new IllegalArgumentException("Non-finite JSON number");
            return number;
        }
        if (value instanceof Map<?, ?> source) {
            var result = new LinkedHashMap<String, Object>();
            source.forEach((key, item) -> {
                if (!(key instanceof String name)) throw new IllegalArgumentException("JSON object keys must be strings");
                result.put(name, copy(item));
            });
            return Collections.unmodifiableMap(result);
        }
        if (value instanceof List<?> source) {
            var result = new ArrayList<Object>();
            source.forEach(item -> result.add(copy(item)));
            return Collections.unmodifiableList(result);
        }
        throw new IllegalArgumentException("Expected JSON-compatible input");
    }
}
