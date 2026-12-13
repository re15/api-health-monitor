package com.healthmonitor.api;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.healthmonitor.PostgresTestBase;
import java.util.UUID;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@AutoConfigureMockMvc
class MonitorApiIntegrationTest extends PostgresTestBase {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper mapper;

    @Test
    void monitorLifecycleStatsAndPublicStatusPage() throws Exception {
        Session alice = register("alice");
        Session bob = register("bob");
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(new MockResponse().setBody("all good"));
            server.enqueue(new MockResponse().setResponseCode(503));
            String url = server.url("/status").toString();

            long id = json(mvc.perform(post("/api/monitors").header(HttpHeaders.AUTHORIZATION, alice.token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(monitorJson("Shop API", url, 60)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("PENDING"))
                    .andReturn().getResponse().getContentAsString()).get("id").asLong();
            String base = "/api/monitors/" + id;

            mvc.perform(post(base + "/check").header(HttpHeaders.AUTHORIZATION, alice.token))
                    .andExpect(jsonPath("$.success").value(true));
            mvc.perform(post(base + "/check").header(HttpHeaders.AUTHORIZATION, alice.token))
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.statusCode").value(503));

            mvc.perform(get(base + "/stats?range=24h").header(HttpHeaders.AUTHORIZATION, alice.token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.checks").value(2))
                    .andExpect(jsonPath("$.failedChecks").value(1))
                    .andExpect(jsonPath("$.uptimePercent").value(50.0))
                    .andExpect(jsonPath("$.series.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)));
            mvc.perform(get("/api/monitors").header(HttpHeaders.AUTHORIZATION, alice.token))
                    .andExpect(jsonPath("$[0].uptime24h").value(50.0))
                    .andExpect(jsonPath("$[0].recent.length()").value(2));

            // Ownership: other users get 404, anonymous gets 401
            mvc.perform(get(base).header(HttpHeaders.AUTHORIZATION, bob.token)).andExpect(status().isNotFound());
            mvc.perform(post(base + "/check").header(HttpHeaders.AUTHORIZATION, bob.token))
                    .andExpect(status().isNotFound());
            mvc.perform(get(base)).andExpect(status().isUnauthorized());

            // Public status page shows the monitor but never its URL
            mvc.perform(get("/api/public/status/" + alice.slug))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.monitors[0].name").value("Shop API"))
                    .andExpect(jsonPath("$.monitors[0].days.length()").value(30))
                    .andExpect(jsonPath("$.recentIncidents[*].cause").value(org.hamcrest.Matchers.everyItem(org.hamcrest.Matchers.nullValue())))
                    .andExpect(content().string(not(containsString(url))));

            // Changing the URL resets state; pausing works; deleting removes it
            mvc.perform(put(base).header(HttpHeaders.AUTHORIZATION, alice.token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(monitorJson("Shop API", url + "?v=2", 60)))
                    .andExpect(jsonPath("$.status").value("PENDING"));
            mvc.perform(post(base + "/pause").header(HttpHeaders.AUTHORIZATION, alice.token))
                    .andExpect(jsonPath("$.status").value("PAUSED"))
                    .andExpect(jsonPath("$.enabled").value(false));
            mvc.perform(delete(base).header(HttpHeaders.AUTHORIZATION, alice.token))
                    .andExpect(status().isNoContent());
            mvc.perform(get(base).header(HttpHeaders.AUTHORIZATION, alice.token)).andExpect(status().isNotFound());
        }
    }

    @Test
    void validationRejectsBadInput() throws Exception {
        Session user = register("val");
        mvc.perform(post("/api/monitors").header(HttpHeaders.AUTHORIZATION, user.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"url\":\"\",\"method\":\"DELETE\",\"timeoutMs\":100}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").exists())
                .andExpect(jsonPath("$.errors.method").exists())
                .andExpect(jsonPath("$.errors.intervalSeconds").exists())
                .andExpect(jsonPath("$.errors.timeoutMs").exists());
        mvc.perform(post("/api/monitors").header(HttpHeaders.AUTHORIZATION, user.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(monitorJson("Too fast", "https://example.com", 10)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("intervalSeconds must be at least 30"));
        mvc.perform(post("/api/monitors").header(HttpHeaders.AUTHORIZATION, user.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(monitorJson("File", "file:///etc/passwd", 60)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("URL must start with http:// or https://"));
        mvc.perform(get("/api/public/status/does-not-exist")).andExpect(status().isNotFound());
    }

    private record Session(String token, String slug) {
    }

    private Session register(String name) throws Exception {
        JsonNode res = json(mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + name + "-" + UUID.randomUUID() + "@example.com\","
                                + "\"password\":\"password123\",\"displayName\":\"" + name + " Ops\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.statusSlug").value(org.hamcrest.Matchers.startsWith(name + "-ops-")))
                .andReturn().getResponse().getContentAsString());
        return new Session("Bearer " + res.get("token").asText(), res.get("user").get("statusSlug").asText());
    }

    private static String monitorJson(String name, String url, int interval) {
        return """
                {"name":"%s","url":"%s","intervalSeconds":%d,"timeoutMs":2000,"failureThreshold":2}"""
                .formatted(name, url, interval);
    }

    private JsonNode json(String body) throws Exception {
        return mapper.readTree(body);
    }
}
