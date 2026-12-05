package org.tvrenamer.controller.util;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** Small null-safe accessors shared by the provider JSON parsers. */
public final class JsonFields {

    private JsonFields() {}

    /**
     * @param o a JSON object, or null
     * @param key a field name
     * @return the field's text exactly as sent (not trimmed), or null if the
     *     object or field is absent, JSON null, not a primitive, or empty
     */
    public static String str(JsonObject o, String key) {
        if (o == null || !o.has(key) || o.get(key).isJsonNull()) {
            return null;
        }
        JsonElement el = o.get(key);
        if (!el.isJsonPrimitive()) {
            return null;
        }
        String s = el.getAsString();
        return (s == null || s.isEmpty()) ? null : s;
    }

    /**
     * @param date a date or year string such as "2019" or "2019-04-02", or null
     * @return the leading four-digit year, or null if absent or not numeric
     */
    public static Integer leadingYear(String date) {
        if (date == null || date.length() < 4) {
            return null;
        }
        try {
            return Integer.parseInt(date.substring(0, 4));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
