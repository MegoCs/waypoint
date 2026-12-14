package io.github.megocs.waypoint.web;

import io.github.megocs.waypoint.TestcontainersConfiguration;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

/**
 * The whole service behind MockMvc, on a real database, with {@link FakeLlmClient} as the LLM. The
 * agent mode is off so that the real client is not even constructed, and the registration limit is
 * out of reach because the tests register far more learners than a service would in a minute.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(
    properties = {"waypoint.agent.mode=off", "waypoint.registration.limit-per-minute=1000000"})
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, FakeLlmClient.class, ApiClient.class})
@interface ApiTest {}
