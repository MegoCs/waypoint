package io.github.megocs.waypoint.skill;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Loads the skill graph once at startup; a malformed graph stops the service from starting. */
@Configuration(proxyBeanMethods = false)
class SkillGraphConfiguration {

  @Bean
  SkillGraph skillGraph(
      @Value("classpath:data/skills.json") Resource skillsFile, JsonMapper jsonMapper) {
    try (InputStream in = skillsFile.getInputStream()) {
      List<SkillEntry> entries = jsonMapper.readValue(in, new TypeReference<>() {});
      return SkillGraph.of(entries.stream().map(SkillEntry::toSkill).toList());
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot read the skill graph from " + skillsFile, e);
    }
  }

  /** The shape of one entry in the starter kit's {@code skills.json}. */
  private record SkillEntry(
      int id, String name, @JsonProperty("parent_id") @Nullable Integer parentId) {

    Skill toSkill() {
      return new Skill(id, name, parentId);
    }
  }
}
