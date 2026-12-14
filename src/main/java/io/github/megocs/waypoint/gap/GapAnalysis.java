package io.github.megocs.waypoint.gap;

import java.util.List;

/** Every requirement of a learner's goal compared with what they know, open gaps first. */
public record GapAnalysis(List<GapItem> items) {

  public GapAnalysis {
    items = List.copyOf(items);
  }

  public List<GapItem> open() {
    return items.stream().filter(GapItem::isOpen).toList();
  }

  public long count(GapItem.Status status) {
    return items.stream().filter(item -> item.status() == status).count();
  }

  public int totalHours() {
    return items.stream().mapToInt(GapItem::estimatedHours).sum();
  }
}
