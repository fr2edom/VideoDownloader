package ru.home.video;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/** Selection by stable job identity, never by title or a recycled list row. */
final class GroupSelection {
    private final Set<String> candidates;
    private final Set<String> selected = new LinkedHashSet<>();

    GroupSelection(Collection<String> ids) {
        candidates = new LinkedHashSet<>(ids);
    }

    boolean contains(String id) { return selected.contains(id); }
    int count() { return selected.size(); }
    int total() { return candidates.size(); }
    void set(String id, boolean checked) {
        if (checked && candidates.contains(id)) selected.add(id);
        else selected.remove(id);
    }
    void selectAll() { selected.addAll(candidates); }
    void clear() { selected.clear(); }
    Set<String> snapshot() { return new LinkedHashSet<>(selected); }

    static Set<String> eligible(Set<String> selected, Collection<String> currentWaiting) {
        Set<String> result = new LinkedHashSet<>(selected);
        result.retainAll(currentWaiting);
        return result;
    }
}
