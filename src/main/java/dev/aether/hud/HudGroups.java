package dev.aether.hud;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * HUD groups: elements arranged as one block.
 * <p>
 * A group is an arrangement, not a container. It lists members and an orientation; laying it out
 * stacks them from the first member's current corner with a fixed spacing, using each element's
 * measured size. Everything else - visibility, scale, opacity, the settings - stays on the element,
 * so grouping can be added and removed without touching saved configuration.
 * <p>
 * A group never duplicates a member: registering the same id twice is refused, and an element in two
 * groups is a player error the layout reports rather than silently ignoring.
 */
public final class HudGroups {

    /** How a group stacks its members. */
    public enum Orientation {
        VERTICAL,
        HORIZONTAL
    }

    /** One named arrangement. */
    public static final class Group {
        private final String id;
        private final List<String> members;
        private Orientation orientation = Orientation.VERTICAL;
        private int spacing = 2;
        private boolean sharedBackground;

        Group(String id, List<String> members) {
            this.id = id;
            this.members = Collections.unmodifiableList(new ArrayList<String>(members));
        }

        public String id() {
            return id;
        }

        public List<String> members() {
            return members;
        }

        public Orientation orientation() {
            return orientation;
        }

        public int spacing() {
            return spacing;
        }

        public boolean sharedBackground() {
            return sharedBackground;
        }

        public void setOrientation(Orientation value) {
            if (value != null) {
                this.orientation = value;
            }
        }

        public void setSpacing(int value) {
            this.spacing = Math.max(0, Math.min(32, value));
        }

        /** Whether the editor draws one card behind the whole group instead of per element. */
        public void setSharedBackground(boolean value) {
            this.sharedBackground = value;
        }

        public boolean contains(String elementId) {
            return members.contains(elementId);
        }
    }

    private final Map<String, Group> groups = new LinkedHashMap<String, Group>();

    /**
     * Registers a group.
     *
     * @throws IllegalArgumentException when the id is blank, the member list is empty, a member is
     *     blank, a member is listed twice, or a member already belongs to another group
     */
    public Group register(String id, List<String> members) {
        if (id == null || id.trim().isEmpty()) {
            throw new IllegalArgumentException("A HUD group needs an id.");
        }
        if (groups.containsKey(id)) {
            throw new IllegalArgumentException("Duplicate HUD group: " + id);
        }
        if (members == null || members.isEmpty()) {
            throw new IllegalArgumentException("A HUD group needs at least one member: " + id);
        }
        List<String> checked = new ArrayList<String>();
        for (String member : members) {
            if (member == null || member.trim().isEmpty()) {
                throw new IllegalArgumentException("Blank member in HUD group " + id);
            }
            if (checked.contains(member)) {
                throw new IllegalArgumentException(member + " is listed twice in HUD group " + id);
            }
            String owner = groupOf(member);
            if (owner != null) {
                throw new IllegalArgumentException(member + " is already in HUD group " + owner);
            }
            checked.add(member);
        }
        Group group = new Group(id, checked);
        groups.put(id, group);
        return group;
    }

    public Group get(String id) {
        Group group = groups.get(id);
        if (group == null) {
            throw new IllegalArgumentException("Unknown HUD group: " + id);
        }
        return group;
    }

    public Group find(String id) {
        return id == null ? null : groups.get(id);
    }

    /** @return the id of the group holding this element, or null. */
    public String groupOf(String elementId) {
        for (Group group : groups.values()) {
            if (group.contains(elementId)) {
                return group.id();
            }
        }
        return null;
    }

    public boolean remove(String id) {
        return groups.remove(id) != null;
    }

    public int size() {
        return groups.size();
    }

    public List<Group> all() {
        return Collections.unmodifiableList(new ArrayList<Group>(groups.values()));
    }

    /**
     * Stacks every group's members from the first member's corner.
     *
     * @return how many elements moved
     */
    public int layout(HudLayout layout, HudSize.Source sizes) {
        int moved = 0;
        for (Group group : groups.values()) {
            if (group.members().isEmpty()) {
                continue;
            }
            HudElement anchor = layout.find(group.members().get(0));
            if (anchor == null) {
                continue;
            }
            int cursorX = anchor.x();
            int cursorY = anchor.y();
            for (String memberId : group.members()) {
                HudElement element = layout.find(memberId);
                if (element == null) {
                    continue;
                }
                if (element.x() != cursorX || element.y() != cursorY) {
                    element.moveTo(cursorX, cursorY);
                    moved++;
                }
                HudSize size = sizes == null ? HudSize.UNKNOWN : sizes.sizeOf(memberId);
                if (size == null) {
                    size = HudSize.UNKNOWN;
                }
                if (group.orientation() == Orientation.VERTICAL) {
                    int height = size.isKnown() ? size.height() : 10;
                    cursorY += height + group.spacing();
                } else {
                    int width = size.isKnown() ? size.width() : 10;
                    cursorX += width + group.spacing();
                }
            }
        }
        return moved;
    }

    /** @return the rectangle a group occupies, for the shared background and the selection box. */
    public int[] bounds(HudLayout layout, HudSize.Source sizes, String groupId) {
        Group group = get(groupId);
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        for (String memberId : group.members()) {
            HudElement element = layout.find(memberId);
            if (element == null) {
                continue;
            }
            HudSize size = sizes == null ? HudSize.UNKNOWN : sizes.sizeOf(memberId);
            int width = size == null || !size.isKnown() ? 10 : size.width();
            int height = size == null || !size.isKnown() ? 10 : size.height();
            minX = Math.min(minX, element.x());
            minY = Math.min(minY, element.y());
            maxX = Math.max(maxX, element.x() + width);
            maxY = Math.max(maxY, element.y() + height);
        }
        if (minX == Integer.MAX_VALUE) {
            return new int[] {0, 0, 0, 0};
        }
        return new int[] {minX, minY, maxX - minX, maxY - minY};
    }
}
