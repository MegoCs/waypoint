package io.github.megocs.waypoint.web;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class OpenApiConfiguration {

  @Bean
  OpenAPI waypointOpenApi(ObjectProvider<BuildProperties> build) {
    // Only Maven writes the build information; a start from an IDE has to do without it.
    String version =
        build.stream().map(BuildProperties::getVersion).findFirst().orElse("development");
    return new OpenAPI()
        .info(
            new Info()
                .title("Waypoint API")
                .version(version)
                .description(
                    """
                    Turns a developer's skills and a goal into a learning path: skill profile, gap \
                    analysis, an ordered path with effort estimates, progress with replanning, and \
                    LLM features that fall back to rules when the LLM is unavailable. Errors are \
                    RFC 9457 problem details.\
                    """));
  }
}
