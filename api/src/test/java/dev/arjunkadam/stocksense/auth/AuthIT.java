package dev.arjunkadam.stocksense.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import dev.arjunkadam.stocksense.support.IntegrationTest;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

class AuthIT extends IntegrationTest {

  private MvcResult login(String email, String password) throws Exception {
    return mvc.perform(MockMvcRequestBuilders.post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}")).andReturn();
  }

  private Cookie refreshCookie(MvcResult r) {
    return r.getResponse().getCookie("ss_refresh");
  }

  @Test
  void loginReturnsAccessTokenAndHttpOnlyRefreshCookie() throws Exception {
    User u = user(Role.MANAGER);
    MvcResult r = login(u.getEmail().toUpperCase(), PASSWORD);
    assertThat(r.getResponse().getStatus()).isEqualTo(200);
    JsonNode body = json.readTree(r.getResponse().getContentAsString());
    assertThat(body.get("tokenType").asText()).isEqualTo("Bearer");
    assertThat(body.get("user").get("role").asText()).isEqualTo("MANAGER");
    String setCookie = r.getResponse().getHeader("Set-Cookie");
    assertThat(setCookie).contains("ss_refresh=", "HttpOnly", "SameSite=Strict", "Path=/api/auth");

    mvc.perform(MockMvcRequestBuilders.get("/api/auth/me").header("Authorization", "Bearer " + body.get("accessToken").asText()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.email").value(u.getEmail()));
  }

  @Test
  void wrongPasswordAndUnknownEmailGetTheSameAnswer() throws Exception {
    user(Role.STAFF);
    MvcResult wrong = login("staff@stocksense.test", "nope-nope");
    MvcResult unknown = login("nobody@stocksense.test", "nope-nope");
    assertThat(wrong.getResponse().getStatus()).isEqualTo(401);
    assertThat(unknown.getResponse().getStatus()).isEqualTo(401);
    assertThat(wrong.getResponse().getContentAsString()).contains("invalid_credentials");
    assertThat(unknown.getResponse().getContentAsString()).contains("invalid_credentials");
  }

  @Test
  void disabledUsersCannotSignIn() throws Exception {
    User u = users.save(new User(unique("off") + "@stocksense.test", "Off", passwordEncoder.encode(PASSWORD),
        Role.STAFF));
    u.setEnabled(false);
    users.save(u);
    assertThat(login(u.getEmail(), PASSWORD).getResponse().getStatus()).isEqualTo(401);
  }

  @Test
  void refreshRotatesAndReplayingAnOldTokenRevokesTheFamily() throws Exception {
    MvcResult first = login(user(Role.STAFF).getEmail(), PASSWORD);
    Cookie original = refreshCookie(first);

    MvcResult rotated = mvc.perform(MockMvcRequestBuilders.post("/api/auth/refresh").cookie(original)).andExpect(status().isOk()).andReturn();
    Cookie next = refreshCookie(rotated);
    assertThat(next.getValue()).isNotEqualTo(original.getValue());

    // A stolen copy of the first token is replayed: refused, and the legitimate successor dies with it.
    mvc.perform(MockMvcRequestBuilders.post("/api/auth/refresh").cookie(original))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("invalid_refresh_token"));
    mvc.perform(MockMvcRequestBuilders.post("/api/auth/refresh").cookie(next)).andExpect(status().isUnauthorized());
  }

  @Test
  void logoutRevokesTheRefreshTokenAndClearsTheCookie() throws Exception {
    Cookie c = refreshCookie(login(user(Role.ADMIN).getEmail(), PASSWORD));
    mvc.perform(MockMvcRequestBuilders.post("/api/auth/logout").cookie(c))
        .andExpect(status().isNoContent())
        .andExpect(header().string("Set-Cookie", org.hamcrest.Matchers.containsString("Max-Age=0")));
    mvc.perform(MockMvcRequestBuilders.post("/api/auth/refresh").cookie(c)).andExpect(status().isUnauthorized());
    mvc.perform(MockMvcRequestBuilders.post("/api/auth/refresh")).andExpect(status().isNoContent());
    mvc.perform(MockMvcRequestBuilders.post("/api/auth/logout")).andExpect(status().isNoContent());
  }

  @Test
  void protectedEndpointsAnswerProblemJson() throws Exception {
    mvc.perform(MockMvcRequestBuilders.get("/api/products"))
        .andExpect(status().isUnauthorized())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("unauthorized"));
    mvc.perform(MockMvcRequestBuilders.get("/api/products").header("Authorization", "Bearer not-a-jwt"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("unauthorized"));
  }

  @Test
  void loginValidatesItsBody() throws Exception {
    mvc.perform(MockMvcRequestBuilders.post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"x\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("validation_failed"))
        .andExpect(jsonPath("$.errors.length()").value(2));
  }

  @Test
  void onlyAdminsListUsersAndReadTheAuditLog() throws Exception {
    mvc.perform(get("/api/users", Role.ADMIN)).andExpect(status().isOk());
    mvc.perform(get("/api/users", Role.MANAGER)).andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("forbidden"));
    mvc.perform(get("/api/audit?action=LOGIN", Role.ADMIN)).andExpect(status().isOk());
    mvc.perform(get("/api/audit?entityType=Product", Role.ADMIN)).andExpect(status().isOk());
    mvc.perform(get("/api/audit", Role.STAFF)).andExpect(status().isForbidden());
  }

  @Test
  void healthAndDocsArePublic() throws Exception {
    mvc.perform(MockMvcRequestBuilders.get("/api/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
    mvc.perform(MockMvcRequestBuilders.get("/api/docs/openapi.json")).andExpect(status().isOk())
        .andExpect(jsonPath("$.info.title").value("StockSense API"));
  }
}
