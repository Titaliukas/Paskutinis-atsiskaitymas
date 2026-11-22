package lt.ktu.paskutinisatsiskaitymas.protocol;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ConsoleProtocolTest {
    private final JsonMessageCodec codec = new JsonMessageCodec();

    @Test
    void roundTripsConsoleMessagesWithExplicitTypes() throws Exception {
        ConsoleRequest request = new ConsoleRequest("stat health 237");
        ConsoleResult result = new ConsoleResult(true, "health set to 237%");
        String requestJson = codec.encode(request);
        String resultJson = codec.encode(result);
        assertTrue(requestJson.contains("\"type\":\"CONSOLE_REQUEST\""));
        assertTrue(resultJson.contains("\"type\":\"CONSOLE_RESULT\""));
        assertEquals(request, codec.decode(requestJson));
        assertEquals(result, codec.decode(resultJson));
        assertEquals(new ConsoleResult(false, "Unknown command"),
                codec.decode("{\"type\":\"CONSOLE_RESULT\",\"success\":false,\"message\":\"Unknown command\"}"));
    }

    @Test
    void rejectsInvalidFieldsAndClientSuppliedPlayerIdentity() {
        for (String json : List.of(
                "{\"type\":\"CONSOLE_REQUEST\"}",
                "{\"type\":\"CONSOLE_REQUEST\",\"line\":false}",
                "{\"type\":\"CONSOLE_REQUEST\",\"line\":\" \"}",
                "{\"type\":\"CONSOLE_REQUEST\",\"line\":\"reset\",\"playerId\":\"another-player\"}",
                "{\"type\":\"CONSOLE_REQUEST\",\"line\":\"" + "x".repeat(ConsoleRequest.MAX_LINE_LENGTH + 1) + "\"}",
                "{\"type\":\"CONSOLE_RESULT\",\"success\":\"true\",\"message\":\"ok\"}",
                "{\"type\":\"CONSOLE_RESULT\",\"success\":true,\"message\":null}")) {
            assertThrows(ProtocolException.class, () -> codec.decode(json), json);
        }
    }
}
