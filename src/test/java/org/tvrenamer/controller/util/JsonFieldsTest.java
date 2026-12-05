package org.tvrenamer.controller.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

public class JsonFieldsTest {

    private static JsonObject obj(String json) {
        return JsonParser.parseString(json).getAsJsonObject();
    }

    @Test
    public void strReturnsPrimitivesAndNullForEverythingElse() {
        JsonObject o = obj("{\"a\":\"x\",\"n\":5,\"z\":null,\"e\":\"\",\"o\":{},\"l\":[1]}");
        assertEquals("x", JsonFields.str(o, "a"));
        assertEquals("5", JsonFields.str(o, "n"));
        assertNull(JsonFields.str(o, "z"));
        assertNull(JsonFields.str(o, "e"));
        assertNull(JsonFields.str(o, "o"));
        assertNull(JsonFields.str(o, "l"));
        assertNull(JsonFields.str(o, "missing"));
        assertNull(JsonFields.str(null, "a"));
    }

    @Test
    public void leadingYearReadsFourDigits() {
        assertEquals(2019, JsonFields.leadingYear("2019-04-02"));
        assertEquals(2019, JsonFields.leadingYear("2019"));
        assertNull(JsonFields.leadingYear("19"));
        assertNull(JsonFields.leadingYear("abcd"));
        assertNull(JsonFields.leadingYear(null));
    }
}
