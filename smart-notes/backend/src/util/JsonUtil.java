package util;

import com.google.gson.*;

import java.lang.reflect.Type;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * Utility wrapper around Google Gson for consistent UTC ISO-8601 JSON serialization.
 */
public class JsonUtil {

    private static final DateTimeFormatter ISO_UTC = DateTimeFormatter.ISO_INSTANT.withZone(ZoneOffset.UTC);

    private static final Gson gson = new GsonBuilder()
            .registerTypeAdapter(Timestamp.class, new JsonSerializer<Timestamp>() {
                @Override
                public JsonElement serialize(Timestamp src, Type typeOfSrc, JsonSerializationContext context) {
                    return new JsonPrimitive(ISO_UTC.format(src.toInstant()));
                }
            })
            .registerTypeAdapter(Timestamp.class, new JsonDeserializer<Timestamp>() {
                @Override
                public Timestamp deserialize(JsonElement json, Type typeOfT, JsonDeserializationContext context)
                        throws JsonParseException {
                    try {
                        String raw = json.getAsString();
                        return Timestamp.from(Instant.parse(raw));
                    } catch (Exception e) {
                        try {
                            return Timestamp.valueOf(json.getAsString());
                        } catch (Exception ex) {
                            return null;
                        }
                    }
                }
            })
            .serializeNulls()
            .create();

    public static String toJson(Object obj) {
        return gson.toJson(obj);
    }

    public static <T> T fromJson(String json, Class<T> classOfT) {
        return gson.fromJson(json, classOfT);
    }

    public static Gson getGson() {
        return gson;
    }
}
