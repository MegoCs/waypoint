package io.github.megocs.waypoint.goal;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import io.github.megocs.waypoint.skill.SkillGraphs;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.FieldSource;
import org.springframework.core.io.ByteArrayResource;
import tools.jackson.databind.json.JsonMapper;

class GoalCatalogTest {

  static final List<GoalTemplate> TEMPLATES = GoalCatalogs.REAL.all();

  private final GoalCatalog catalog = GoalCatalogs.REAL;

  @ParameterizedTest
  @FieldSource("TEMPLATES")
  void everyTemplateMakesAValidGoalWithOneRequirementPerSkill(GoalTemplate template) {
    assertThat(template.toGoal().kind()).isEqualTo(template.kind());
    assertThat(template.toRequirements(RequirementOrigin.TEMPLATE))
        .isNotEmpty()
        .allSatisfy(
            requirement -> assertThat(SkillGraphs.REAL.contains(requirement.skillId())).isTrue())
        .extracting(Requirement::skillId)
        .doesNotHaveDuplicates();
    assertThat(catalog.find(template.id())).contains(template);
  }

  @Test
  void theThreeKindsOfGoalAllHaveTemplates() {
    assertThat(catalog.all()).extracting(GoalTemplate::kind).contains(GoalKind.values());
    assertThat(catalog.all()).extracting(GoalTemplate::id).doesNotHaveDuplicates();
  }

  @Test
  void aTemplateThatNamesAnUnknownSkillStopsTheService() {
    String templates =
        """
        [{ "id": "cobol", "kind": "STACK", "title": "Mainframes", "description": "", "keywords": [],
           "skills": [{ "name": "COBOL", "level": "BEGINNER" }] }]
        """;

    assertThatIllegalStateException()
        .isThrownBy(() ->
            new GoalCatalog(
                new ByteArrayResource(templates.getBytes(UTF_8)),
                new JsonMapper(),
                SkillGraphs.REAL))
        .withMessageContaining("cobol")
        .withMessageContaining("COBOL");
  }

  @ParameterizedTest
  @CsvSource({
    "ROLE, Become a backend engineer working in Java and Spring, backend-java",
    "ROLE, Senior .NET backend developer, backend-dotnet",
    "ROLE, 'Backend developer, Python and FastAPI', backend-python",
    "ROLE, React front-end developer, frontend-react",
    "ROLE, Full-stack TypeScript developer, fullstack-typescript",
    "ROLE, DevOps engineer running Kubernetes, devops-engineer",
    "ROLE, Data engineer who builds ETL pipelines, data-engineer",
    "STACK, Move from .NET to Java and Spring Boot, stack-spring",
    "STACK, Write Android apps in Kotlin, stack-android-kotlin",
    "PROJECT, Launch a subscription product of my own, project-saas",
    "PROJECT, A chatbot that answers questions about our documents, project-rag-assistant",
  })
  void picksTheTemplateAPersonWouldPick(GoalKind kind, String title, String templateId) {
    assertThat(catalog.bestMatch(new Goal(kind, title, "")))
        .map(GoalTemplate::id)
        .contains(templateId);
  }

  @ParameterizedTest
  @CsvSource({
    "ROLE, Frontend Engineer, frontend-react",
    "ROLE, DevOps Engineer, devops-engineer",
    "ROLE, Platform Engineer, devops-engineer",
    "ROLE, Data Engineer, data-engineer",
    "ROLE, AI Engineer, ai-engineer",
    "ROLE, QA Engineer, qa-automation",
    "ROLE, Full-stack Engineer, fullstack-typescript",
    "STACK, Flutter, stack-flutter",
    "STACK, Learn Kotlin, stack-android-kotlin",
    "PROJECT, Build a SaaS, project-saas",
  })
  void aPlainTitleNeedsOnlyOneTellingKeyword(GoalKind kind, String title, String templateId) {
    assertThat(catalog.bestMatch(new Goal(kind, title, "")))
        .map(GoalTemplate::id)
        .contains(templateId);
  }

  @ParameterizedTest
  @CsvSource({
    "PROJECT, Launch a podcast",
    "PROJECT, Scan old family documents",
    "ROLE, Real estate agent",
    "ROLE, Quality manager",
    "STACK, React Native",
    "STACK, React Native mobile apps",
    "ROLE, React Native developer",
  })
  void oneEverydayWordIsNotEnough(GoalKind kind, String title) {
    assertThat(catalog.bestMatch(new Goal(kind, title, ""))).isEmpty();
  }

  @Test
  void everydayWordsStillCountTogetherWithOtherKeywords() {
    assertThat(catalog.bestMatch(new Goal(GoalKind.PROJECT, "Launch my startup", "")))
        .map(GoalTemplate::id)
        .contains("project-saas");
    assertThat(catalog.bestMatch(new Goal(GoalKind.ROLE, "Builder of AI agents", "")))
        .map(GoalTemplate::id)
        .contains("ai-engineer");
  }

  @Test
  void readsTheDescriptionAsWellAsTheTitle() {
    var goal = new Goal(GoalKind.ROLE, "My next job", "Backend work on the JVM, mostly Java.");

    assertThat(catalog.bestMatch(goal)).map(GoalTemplate::id).contains("backend-java");
  }

  @ParameterizedTest
  @CsvSource({
    "ROLE, Backend engineer, five backend templates fit equally well",
    "STACK, Mobile apps, Flutter and Android fit equally well",
    "PROJECT, Get better at Python, one keyword of a template of another kind is too little",
    "PROJECT, Restore a wooden boat, nothing fits",
  })
  void picksNothingRatherThanGuessing(GoalKind kind, String title, String why) {
    assertThat(catalog.bestMatch(new Goal(kind, title, ""))).as(why).isEmpty();
  }

  @Test
  void theKindDecidesBetweenTemplatesWithTheSameKeywords() {
    String title = "Java and Spring";

    assertThat(catalog.bestMatch(new Goal(GoalKind.ROLE, title, "")))
        .map(GoalTemplate::id)
        .contains("backend-java");
    assertThat(catalog.bestMatch(new Goal(GoalKind.STACK, title, "")))
        .map(GoalTemplate::id)
        .contains("stack-spring");
    assertThat(catalog.bestMatch(new Goal(GoalKind.PROJECT, title, ""))).isEmpty();
  }
}
