package com.magiii.televipnext.features.ai.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;

import java.io.IOException;

public class AiSseParserPerfTest {

    @Test
    public void openAiChatDropsPureTextDeltasAndPreservesFullContentAndToolCalls() throws IOException {
        String sse = ""
                + "data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"think1 \"}}]}\n\n"
                + "data: {\"choices\":[{\"delta\":{\"content\":\"Hello \"}}]}\n\n"
                + "data: {\"choices\":[{\"delta\":{\"content\":\"mid \",\"tool_calls\":[{\"index\":0,\"id\":\"call_1\",\"function\":{\"name\":\"search\",\"arguments\":\"{\\\"q\\\":\\\"\"}}]}}]}\n\n"
                + "data: {\"choices\":[{\"delta\":{\"content\":\"world\"}}]}\n\n"
                + "data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"hi\\\"}\"}}]}}]}\n\n"
                + "data: {\"choices\":[],\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":5}}\n\n"
                + "data: [DONE]\n\n";

        AiSseParser.SseStreamAccumulator acc =
                new AiSseParser.SseStreamAccumulator(AiProtocol.OPENAI_CHAT_COMPLETIONS, true);
        for (String line : sse.split("\n")) {
            acc.feedLine(line, null, null);
        }
        acc.finishBuffer(null, null);

        // Only the 2 tool_call chunks + 1 usage chunk should be retained (pure text/reasoning dropped)
        assertEquals(3, acc.rawEvents.size());

        JsonObject finalObj = acc.buildFinalJsonObject();
        JsonObject msg = finalObj.getAsJsonArray("choices").get(0).getAsJsonObject().getAsJsonObject("message");
        assertEquals("Hello mid world", msg.get("content").getAsString());
        assertEquals("think1 ", msg.get("reasoning_content").getAsString());
        JsonArray tcs = msg.getAsJsonArray("tool_calls");
        assertNotNull(tcs);
        assertEquals(1, tcs.size());
        assertEquals("call_1", tcs.get(0).getAsJsonObject().get("id").getAsString());
        assertEquals("search", tcs.get(0).getAsJsonObject().getAsJsonObject("function").get("name").getAsString());
        assertEquals("{\"q\":\"hi\"}", tcs.get(0).getAsJsonObject().getAsJsonObject("function").get("arguments").getAsString());

        // Also verify unwrapSseToResponseJson uses pre-accumulated text/thinking
        JsonObject unwrapped = JsonParser.parseString(
                AiSseParser.unwrapSseToResponseJson(sse, AiProtocol.OPENAI_CHAT_COMPLETIONS)).getAsJsonObject();
        JsonObject unwrappedMsg = unwrapped.getAsJsonArray("choices").get(0).getAsJsonObject().getAsJsonObject("message");
        assertEquals("Hello mid world", unwrappedMsg.get("content").getAsString());
        assertEquals("think1 ", unwrappedMsg.get("reasoning_content").getAsString());
    }

    @Test
    public void openAiResponsesDropsPureTextDeltasAndPreservesOutput() throws IOException {
        String sse = ""
                + "data: {\"type\":\"response.reasoning_summary_text.delta\",\"delta\":\"Plan \"}\n\n"
                + "data: {\"type\":\"response.output_text.delta\",\"delta\":\"Part 1 \"}\n\n"
                + "data: {\"type\":\"response.output_text.delta\",\"delta\":\"Part 2\"}\n\n"
                + "data: {\"type\":\"response.output_item.done\",\"item\":{\"type\":\"function_call\",\"name\":\"ping\",\"arguments\":\"{}\"}}\n\n";

        AiSseParser.SseStreamAccumulator acc =
                new AiSseParser.SseStreamAccumulator(AiProtocol.OPENAI_RESPONSES, true);
        for (String line : sse.split("\n")) {
            acc.feedLine(line, null, null);
        }
        acc.finishBuffer(null, null);

        assertEquals(1, acc.rawEvents.size());
        JsonObject finalObj = acc.buildFinalJsonObject();
        assertEquals("Part 1 Part 2", finalObj.get("output_text").getAsString());
        JsonArray output = finalObj.getAsJsonArray("output");
        assertEquals(2, output.size());
        assertEquals("function_call", output.get(0).getAsJsonObject().get("type").getAsString());
        assertEquals("reasoning", output.get(1).getAsJsonObject().get("type").getAsString());
        assertTrue(output.get(1).getAsJsonObject().getAsJsonArray("summary").get(0)
                .getAsJsonObject().get("text").getAsString().contains("Plan "));
    }
}
