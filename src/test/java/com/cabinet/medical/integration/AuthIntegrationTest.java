package com.cabinet.medical.integration;

import com.cabinet.medical.entity.User;
import com.cabinet.medical.repository.UserRepository;
import com.cabinet.medical.security.JwtService;
import com.fasterxml.jackson.databind.JsonNode;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

class AuthIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtService jwtService;

    @Test
    @DisplayName("Inscription : compte PATIENT, jeton valide, email normalisé")
    void registerCreatesPatient() throws Exception {
        MvcResult result = perform(jsonPost("/api/auth/register", Map.of("email", "Nouveau.Patient@Test.Local",
                "password", "Motdepasse1", "firstName", "Nadia", "lastName", "Test")), null);
        assertThat(result.getResponse().getStatus()).isEqualTo(201);
        JsonNode body = json(result);
        assertThat(body.get("role").asText()).isEqualTo("PATIENT");
        assertThat(body.get("email").asText()).isEqualTo("nouveau.patient@test.local");
        assertThat(body.get("patientId").isNumber()).isTrue();

        MvcResult validate = perform(get("/api/auth/validate"), body.get("token").asText());
        assertThat(validate.getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("Inscription : téléphone facultatif (vide accepté), sinon 10 chiffres")
    void phoneIsOptional() throws Exception {
        MvcResult empty = perform(jsonPost("/api/auth/register", Map.of("email", "sans.tel@test.local",
                "password", "Motdepasse1", "firstName", "A", "lastName", "B", "phone", "")), null);
        assertThat(empty.getResponse().getStatus()).isEqualTo(201);
        MvcResult invalid = perform(jsonPost("/api/auth/register", Map.of("email", "tel.faux@test.local",
                "password", "Motdepasse1", "firstName", "A", "lastName", "B", "phone", "0612")), null);
        assertThat(invalid.getResponse().getStatus()).isEqualTo(400);
    }

    @Test
    @DisplayName("Inscription : mot de passe faible refusé (400 avec détail)")
    void weakPasswordRejected() throws Exception {
        for (String weak : new String[] { "abc123", "motdepasse", "12345678" }) {
            MvcResult result = perform(jsonPost("/api/auth/register", Map.of("email", "faible@test.local",
                    "password", weak, "firstName", "A", "lastName", "B")), null);
            assertThat(result.getResponse().getStatus()).as(weak).isEqualTo(400);
            assertThat(json(result).get("errors").get(0).asText()).startsWith("password:");
        }
    }

    @Test
    @DisplayName("Inscription : email déjà utilisé (casse ignorée) => 409")
    void duplicateEmailRejected() throws Exception {
        registerPatient("doublon@test.local");
        MvcResult result = perform(jsonPost("/api/auth/register", Map.of("email", "DOUBLON@test.local",
                "password", "Motdepasse1", "firstName", "A", "lastName", "B")), null);
        assertThat(result.getResponse().getStatus()).isEqualTo(409);
    }

    @Test
    @DisplayName("Connexion : même réponse 401 pour un email inconnu et un mauvais mot de passe")
    void loginFailuresAreIndistinguishable() throws Exception {
        registerPatient("connu@test.local");
        MvcResult wrongPassword = perform(jsonPost("/api/auth/login",
                Map.of("email", "connu@test.local", "password", "Mauvais123")), null);
        MvcResult unknownEmail = perform(jsonPost("/api/auth/login",
                Map.of("email", "inconnu@test.local", "password", "Mauvais123")), null);
        assertThat(wrongPassword.getResponse().getStatus()).isEqualTo(401);
        assertThat(unknownEmail.getResponse().getStatus()).isEqualTo(401);
        assertThat(json(wrongPassword).get("message")).isEqualTo(json(unknownEmail).get("message"));
    }

    @Test
    @DisplayName("Connexion : après 5 échecs, 429 avec Retry-After, même avec le bon mot de passe")
    void loginIsRateLimited() throws Exception {
        registerPatient("cible@test.local");
        for (int i = 0; i < 5; i++) {
            MvcResult failure = perform(jsonPost("/api/auth/login",
                    Map.of("email", "cible@test.local", "password", "Essai" + i + "abc")), null);
            assertThat(failure.getResponse().getStatus()).isEqualTo(401);
        }
        MvcResult blocked = perform(jsonPost("/api/auth/login",
                Map.of("email", "cible@test.local", "password", "Patient2026")), null);
        assertThat(blocked.getResponse().getStatus()).isEqualTo(429);
        assertThat(blocked.getResponse().getHeader("Retry-After")).isNotBlank();
    }

    @Test
    @DisplayName("Déconnexion : le jeton est révoqué (401 ensuite)")
    void logoutRevokesToken() throws Exception {
        Account patient = registerPatient("logout@test.local");
        assertThat(perform(post("/api/auth/logout"), patient.token()).getResponse().getStatus()).isEqualTo(204);
        assertThat(perform(get("/api/auth/me"), patient.token()).getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    @DisplayName("Changement de mot de passe par l'admin : anciens jetons révoqués")
    void passwordChangeRevokesTokens() throws Exception {
        Account patient = registerPatient("change@test.local");
        MvcResult update = perform(put("/api/users/" + patient.userId()).contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(Map.of(
                "email", "change@test.local", "password", "Nouveau2026", "firstName", "A", "lastName", "B"))),
                admin().token());
        assertThat(update.getResponse().getStatus()).isEqualTo(200);
        assertThat(perform(get("/api/auth/me"), patient.token()).getResponse().getStatus()).isEqualTo(401);
        assertThat(login("change@test.local", "Nouveau2026").token()).isNotBlank();
    }

    @Test
    @DisplayName("Sans jeton, jeton invalide ou signé avec une autre clé : 401 JSON")
    void invalidTokensGet401() throws Exception {
        MvcResult noToken = perform(get("/api/appointments/me"), null);
        assertThat(noToken.getResponse().getStatus()).isEqualTo(401);
        assertThat(noToken.getResponse().getContentType()).startsWith("application/json");
        assertThat(noToken.getResponse().getHeader("WWW-Authenticate")).isEqualTo("Bearer");

        assertThat(perform(get("/api/appointments/me"), "pas.un.jeton").getResponse().getStatus()).isEqualTo(401);

        Account patient = registerPatient("forge@test.local");
        String forged = Jwts.builder().subject(String.valueOf(patient.userId())).claim("role", "ADMIN")
                .claim("ver", 0).expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor("une-autre-cle-de-32-octets-minimum!!".getBytes(StandardCharsets.UTF_8)))
                .compact();
        assertThat(perform(get("/api/users"), forged).getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    @DisplayName("Un jeton dont le rôle ne correspond plus au compte est refusé")
    void tokenWithStaleRoleRejected() throws Exception {
        Account patient = registerPatient("role@test.local");
        // Copie détachée du compte patient avec le rôle ADMIN : jeton bien signé mais rôle faux
        User user = userRepository.findById(patient.userId()).orElseThrow();
        user.setRole(User.Role.ADMIN);
        String tokenClaimingAdmin = jwtService.generateToken(user, null);
        assertThat(perform(get("/api/users"), tokenClaimingAdmin).getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    @DisplayName("Annuaire public des médecins : ni email ni téléphone")
    void publicDoctorsHideContactData() throws Exception {
        createDoctor("annuaire@cabinet.test");
        MvcResult result = perform(get("/api/doctors"), null);
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        JsonNode doctor = json(result).get(0);
        assertThat(doctor.has("email")).isFalse();
        assertThat(doctor.has("phone")).isFalse();
        assertThat(doctor.get("specialty").asText()).isEqualTo("Généraliste");
    }

    @Test
    @DisplayName("Erreurs : JSON mal formé => 400 sans détail technique")
    void malformedJsonDoesNotLeak() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": ")).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        String body = result.getResponse().getContentAsString();
        assertThat(body).doesNotContain("Exception").doesNotContain("jackson").doesNotContain("at [Source");
    }

    @Test
    @DisplayName("Le compte administrateur est créé par le seed et ne peut être ni modifié ni supprimé par l'API")
    void seededAdminIsProtected() throws Exception {
        Account admin = admin();
        MvcResult deleteAdmin = perform(delete("/api/users/" + admin.userId()), admin.token());
        assertThat(deleteAdmin.getResponse().getStatus()).isEqualTo(403);
        assertThat(userRepository.findByEmail(ADMIN_EMAIL)).isPresent();
    }
}
