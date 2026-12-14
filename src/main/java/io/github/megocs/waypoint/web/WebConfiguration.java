package io.github.megocs.waypoint.web;

import io.github.megocs.waypoint.learner.AccessKeys;
import java.util.Locale;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.i18n.FixedLocaleResolver;

@Configuration(proxyBeanMethods = false)
class WebConfiguration implements WebMvcConfigurer {

  private final AccessKeys accessKeys;

  WebConfiguration(AccessKeys accessKeys) {
    this.accessKeys = accessKeys;
  }

  @Override
  public void addInterceptors(InterceptorRegistry registry) {
    registry
        .addInterceptor(new AccessKeyInterceptor(accessKeys))
        .addPathPatterns(AccessKeyInterceptor.LEARNER_AND_BELOW);
  }

  /**
   * The service speaks English only. By default Spring would follow {@code Accept-Language}, and
   * because Bean Validation ships translations, a German browser would get English problem details
   * with German field errors.
   */
  @Bean
  LocaleResolver localeResolver() {
    return new FixedLocaleResolver(Locale.ENGLISH);
  }
}
