package io.github.megocs.waypoint.skill;

/** A skill id that is not part of the skill graph. */
public class UnknownSkillException extends RuntimeException {

  private final int skillId;

  public UnknownSkillException(int skillId) {
    super("There is no skill with id " + skillId + " in the skill graph");
    this.skillId = skillId;
  }

  public int skillId() {
    return skillId;
  }
}
