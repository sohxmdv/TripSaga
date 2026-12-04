package com.tripsaga.booking;

import com.jayway.jsonpath.JsonPath;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Test-only accounts, seeded from src/test/resources/config/application.properties. */
final class TestAuth {

    static final String USER = "test-user";
    static final String USER_PASSWORD = "test-user-pass";
    static final String ADMIN = "test-admin";
    static final String ADMIN_PASSWORD = "test-admin-pass";

    private TestAuth() {
    }

    static String login(MockMvc mockMvc, String username, String password) throws Exception {
        String json = mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.token");
    }
}
