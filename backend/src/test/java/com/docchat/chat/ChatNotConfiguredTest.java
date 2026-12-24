package com.docchat.chat;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** With a blank key the app must still start, using the real Gemini setup, and chat must refuse cleanly. */
@SpringBootTest(properties = "GEMINI_API_KEY=")
@AutoConfigureMockMvc
class ChatNotConfiguredTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void startsButRefusesToChat() throws Exception {
        mvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"Hi\"}"))
                .andExpect(status().isServiceUnavailable());
    }
}
