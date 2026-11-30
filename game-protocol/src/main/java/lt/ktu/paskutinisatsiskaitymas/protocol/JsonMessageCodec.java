package lt.ktu.paskutinisatsiskaitymas.protocol;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.CoercionAction;
import com.fasterxml.jackson.databind.cfg.CoercionInputShape;
import com.fasterxml.jackson.databind.type.LogicalType;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.MapperFeature;

/** Thread-safe after construction; serializes transport DTOs only, using a fixed type allowlist. */
public final class JsonMessageCodec {
    public static final int MAX_MESSAGE_CHARACTERS = 8192;
    private final ObjectMapper mapper = JsonMapper.builder()
            .findAndAddModules()
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
            .enable(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .build();

    public JsonMessageCodec() {
        var text = mapper.coercionConfigFor(LogicalType.Textual);
        text.setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail);
        text.setCoercion(CoercionInputShape.Integer, CoercionAction.Fail);
        text.setCoercion(CoercionInputShape.Float, CoercionAction.Fail);
    }

    public String encode(Message message) throws ProtocolException {
        if (message == null) {
            throw new ProtocolException("Message is required", null);
        }
        try {
            return mapper.writeValueAsString(message);
        } catch (JsonProcessingException exception) {
            throw new ProtocolException("Cannot encode message", exception);
        }
    }

    public Message decode(String json) throws ProtocolException {
        if (json == null || json.length() > MAX_MESSAGE_CHARACTERS) {
            throw new ProtocolException("Missing or oversized message", null);
        }
        try {
            Message message = mapper.readValue(json, Message.class);
            if (message == null) {
                throw new ProtocolException("Message is required", null);
            }
            return message;
        } catch (JsonProcessingException exception) {
            throw new ProtocolException("Invalid message", exception);
        }
    }
}
