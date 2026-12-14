package io.github.megocs.waypoint.web;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.tags.Tag;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The parts of the OpenAPI document that do not belong to any one endpoint. */
@Configuration(proxyBeanMethods = false)
class OpenApiConfiguration {

  /** The tags are declared here, once, so that the documentation follows the learner's journey. */
  @Bean
  OpenAPI waypointApi() {
    return new OpenAPI()
        .info(
            new Info()
                .title("Waypoint API")
                .version("v1")
                .description(
                    """
                    Turns the skills a developer has and the goal they want into a learning path: \
                    create a learner, set a goal, look at the gap, generate the path and work \
                    through it step by step. The path follows every change to the profile, the \
                    goal and its requirements.

                    Where an LLM is involved, the API answers with or without it: a `source` field \
                    tells who wrote something and a `notice` tells when rules had to stand in for \
                    the LLM. Errors are RFC 9457 problem details.
                    """))
        .addTagsItem(tag("Reference data", "The skill graph and the ready-made goals"))
        .addTagsItem(tag("Learners", "Who is learning, what they know and what they aim for"))
        .addTagsItem(tag("Gap analysis", "What the goal requires compared with what is known"))
        .addTagsItem(tag("Learning path", "The steps to take, progress and what changed and why"))
        .addTagsItem(tag("Agent", "The state of the LLM integration"));
  }

  private static Tag tag(String name, String description) {
    return new Tag().name(name).description(description);
  }
}
