package io.github.megocs.waypoint.skill;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.toUnmodifiableList;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * The immutable forest of skills the service plans against. Validated on construction: ids are
 * unique, every parent exists and no skill is its own ancestor, so traversals always terminate.
 */
public final class SkillGraph {

  private final Map<Integer, Skill> byId;
  private final Map<String, Skill> byLowerCaseName;
  private final Map<Integer, List<Skill>> childrenByParentId;

  private SkillGraph(Map<Integer, Skill> byId) {
    this.byId = Collections.unmodifiableMap(new LinkedHashMap<>(byId));
    this.byLowerCaseName = new LinkedHashMap<>();
    byId.values().forEach(skill -> byLowerCaseName.putIfAbsent(normalise(skill.name()), skill));
    this.childrenByParentId =
        byId.values().stream()
            .filter(skill -> !skill.isRoot())
            .sorted(Comparator.comparing(Skill::name, String.CASE_INSENSITIVE_ORDER))
            .collect(groupingBy(Skill::parentId, toUnmodifiableList()));
  }

  public static SkillGraph of(Collection<Skill> skills) {
    var byId = new LinkedHashMap<Integer, Skill>();
    for (Skill skill : skills) {
      if (byId.putIfAbsent(skill.id(), skill) != null) {
        throw new IllegalArgumentException("Duplicate skill id " + skill.id());
      }
    }
    for (Skill skill : skills) {
      if (!skill.isRoot() && !byId.containsKey(skill.parentId())) {
        throw new IllegalArgumentException(
            "Skill '%s' refers to unknown parent %d".formatted(skill.name(), skill.parentId()));
      }
      rejectCycle(skill, byId);
    }
    return new SkillGraph(byId);
  }

  private static void rejectCycle(Skill start, Map<Integer, Skill> byId) {
    Set<Integer> seen = new HashSet<>();
    for (Skill current = start; current != null; current = parentOf(current, byId)) {
      if (!seen.add(current.id())) {
        throw new IllegalArgumentException(
            "Skill '%s' is its own ancestor".formatted(start.name()));
      }
    }
  }

  private static @Nullable Skill parentOf(Skill skill, Map<Integer, Skill> byId) {
    return skill.isRoot() ? null : byId.get(skill.parentId());
  }

  public Collection<Skill> all() {
    return byId.values();
  }

  public int size() {
    return byId.size();
  }

  public boolean contains(int skillId) {
    return byId.containsKey(skillId);
  }

  public Optional<Skill> find(int skillId) {
    return Optional.ofNullable(byId.get(skillId));
  }

  /** The skill with this id; use when the id is already known to be valid. */
  public Skill get(int skillId) {
    return find(skillId).orElseThrow(() -> new UnknownSkillException(skillId));
  }

  public Optional<Skill> findByName(String name) {
    return Optional.ofNullable(byLowerCaseName.get(normalise(name)));
  }

  public Optional<Skill> parentOf(int skillId) {
    return Optional.ofNullable(parentOf(get(skillId), byId));
  }

  /** Ancestors from the direct parent up to the root. */
  public List<Skill> ancestorsOf(int skillId) {
    return Stream.iterate(parentOf(get(skillId), byId), s -> s != null, s -> parentOf(s, byId))
        .toList();
  }

  public List<Skill> childrenOf(int skillId) {
    return childrenByParentId.getOrDefault(get(skillId).id(), List.of());
  }

  /** Every skill below this one, at any depth. */
  public List<Skill> descendantsOf(int skillId) {
    var descendants = new ArrayList<Skill>();
    for (Skill child : childrenOf(skillId)) {
      descendants.add(child);
      descendants.addAll(descendantsOf(child.id()));
    }
    return List.copyOf(descendants);
  }

  /** Other skills that share this skill's parent; root skills have no siblings. */
  public List<Skill> siblingsOf(int skillId) {
    return parentOf(skillId)
        .map(parent -> childrenOf(parent.id()).stream().filter(s -> s.id() != skillId).toList())
        .orElse(List.of());
  }

  /** Distance from the root: 0 for a root skill. */
  public int depthOf(int skillId) {
    return ancestorsOf(skillId).size();
  }

  /** Whether other skills build on this one. */
  public boolean isFoundation(int skillId) {
    return !childrenOf(skillId).isEmpty();
  }

  private static String normalise(String name) {
    return name.strip().toLowerCase(Locale.ROOT);
  }
}
