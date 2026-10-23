package com.cabinet.medical.integration;

import com.cabinet.medical.security.LoginAttemptService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.PostgreSQLContainer;

import java.security.SecureRandom;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Base des tests d'intégration : application complète + vrai PostgreSQL (Testcontainers),
 * schéma créé par les migrations Flyway. Le conteneur est partagé par toutes les classes
 * de test ; les tables sont vidées avant chaque test (le compte admin du seed est conservé).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class AbstractIntegrationTest {

    protected static final String ADMIN_EMAIL = "admin@cabinet.test";
    protected static final String ADMIN_PASSWORD = "AdminTest2026";
    protected static final ZoneId CLINIC_ZONE = ZoneId.of("Africa/Casablanca");

    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine")
            .withCreateContainerCmdModifier(cmd -> cmd.withName("pf-spring-boot-jwt-rest-api-test-" + UUID.randomUUID()
                    .toString().substring(0, 8)));

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        // Clé JWT aléatoire à chaque exécution : aucune clé dans le dépôt
        byte[] key = new byte[48];
        new SecureRandom().nextBytes(key);
        String secret = Base64.getEncoder().encodeToString(key);
        registry.add("jwt.secret", () -> secret);
    }

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @Autowired
    protected LoginAttemptService loginAttemptService;

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.execute("DELETE FROM appointment");
        jdbcTemplate.execute("DELETE FROM timeslot");
        jdbcTemplate.execute("DELETE FROM patient");
        jdbcTemplate.execute("DELETE FROM doctor");
        jdbcTemplate.execute("DELETE FROM users WHERE role <> 'ADMIN'");
        loginAttemptService.reset();
    }

    // ------------------------------------------------------------------ helpers HTTP

    protected MvcResult perform(MockHttpServletRequestBuilder request, String token) throws Exception {
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return mockMvc.perform(request).andReturn();
    }

    protected MockHttpServletRequestBuilder jsonPost(String url, Object body) throws Exception {
        return post(url).contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
    }

    protected JsonNode json(MvcResult result) throws Exception {
        String body = result.getResponse().getContentAsString();
        return body.isEmpty() ? objectMapper.nullNode() : objectMapper.readTree(body);
    }

    // ------------------------------------------------------------------ jeux de données

    /** Compte connecté : jeton et identifiants. */
    protected record Account(String token, long userId, Long patientId, Long doctorId) {
    }

    protected Account login(String email, String password) throws Exception {
        MvcResult result = perform(jsonPost("/api/auth/login", Map.of("email", email, "password", password)), null);
        if (result.getResponse().getStatus() != 200) {
            throw new IllegalStateException("Connexion impossible : " + result.getResponse().getContentAsString());
        }
        return toAccount(json(result));
    }

    protected Account admin() throws Exception {
        return login(ADMIN_EMAIL, ADMIN_PASSWORD);
    }

    protected Account registerPatient(String email) throws Exception {
        MvcResult result = perform(jsonPost("/api/auth/register", Map.of(
                "email", email, "password", "Patient2026", "firstName", "Prénom", "lastName", "Patient")), null);
        if (result.getResponse().getStatus() != 201) {
            throw new IllegalStateException("Inscription impossible : " + result.getResponse().getContentAsString());
        }
        return toAccount(json(result));
    }

    protected Account createDoctor(String email) throws Exception {
        MvcResult result = perform(jsonPost("/api/users/doctor", Map.of(
                "email", email, "password", "Doctor2026", "firstName", "Docteur", "lastName", "Test",
                "specialty", "Généraliste")), admin().token());
        if (result.getResponse().getStatus() != 201) {
            throw new IllegalStateException("Création du médecin impossible : "
                    + result.getResponse().getContentAsString());
        }
        return login(email, "Doctor2026");
    }

    /** Crée un créneau 09:00-12:00 le jour de {@code date} pour le médecin connecté. */
    protected long createSlot(Account doctor, LocalDate date) throws Exception {
        MvcResult result = perform(jsonPost("/api/timeslots", Map.of(
                "dayOfWeek", date.getDayOfWeek().name(), "startTime", "09:00", "endTime", "12:00")), doctor.token());
        if (result.getResponse().getStatus() != 201) {
            throw new IllegalStateException("Création du créneau impossible : "
                    + result.getResponse().getContentAsString());
        }
        return json(result).get("id").asLong();
    }

    protected MvcResult book(Account patient, Account doctor, LocalDate date, String time) throws Exception {
        return perform(jsonPost("/api/appointments", Map.of(
                "doctorId", doctor.doctorId(), "dateTime", date + "T" + time, "reason", "Consultation")),
                patient.token());
    }

    protected long bookOk(Account patient, Account doctor, LocalDate date, String time) throws Exception {
        MvcResult result = book(patient, doctor, date, time);
        if (result.getResponse().getStatus() != 201) {
            throw new IllegalStateException("Réservation impossible : " + result.getResponse().getContentAsString());
        }
        return json(result).get("id").asLong();
    }

    /** Un mardi dans au moins une semaine (dans le fuseau du cabinet). */
    protected static LocalDate nextWeekTuesday() {
        return LocalDate.now(CLINIC_ZONE).plusWeeks(1).with(TemporalAdjusters.nextOrSame(DayOfWeek.TUESDAY));
    }

    protected MvcResult getAs(String url, Account account) throws Exception {
        return perform(get(url), account == null ? null : account.token());
    }

    private static Account toAccount(JsonNode node) {
        return new Account(node.get("token").asText(), node.get("userId").asLong(),
                node.hasNonNull("patientId") ? node.get("patientId").asLong() : null,
                node.hasNonNull("doctorId") ? node.get("doctorId").asLong() : null);
    }
}
