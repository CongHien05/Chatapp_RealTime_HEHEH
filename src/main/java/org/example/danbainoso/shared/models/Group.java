package org.example.danbainoso.shared.models;

import java.io.Serializable;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

public class Group implements Serializable {
    private static final long serialVersionUID = 1L;

    private int groupId;
    private String groupName;
    private int creatorId;
    private Timestamp createdAt;

    // Transient fields (not stored in DB)
    private transient String creatorName;
    private transient List<User> members;
    private transient int memberCount;

    // Constructors
    public Group() {
        this.members = new ArrayList<>();
    }

    public Group(String groupName, int creatorId) {
        this();
        this.groupName = groupName;
        this.creatorId = creatorId;
    }

    public Group(int groupId, String groupName, int creatorId) {
        this(groupName, creatorId);
        this.groupId = groupId;
    }

    // Getters and Setters
    public int getGroupId() {
        return groupId;
    }

    public void setGroupId(int groupId) {
        this.groupId = groupId;
    }

    public String getGroupName() {
        return groupName;
    }

    public void setGroupName(String groupName) {
        this.groupName = groupName;
    }

    public int getCreatorId() {
        return creatorId;
    }

    public void setCreatorId(int creatorId) {
        this.creatorId = creatorId;
    }

    public Timestamp getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Timestamp createdAt) {
        this.createdAt = createdAt;
    }

    public String getCreatorName() {
        return creatorName;
    }

    public void setCreatorName(String creatorName) {
        this.creatorName = creatorName;
    }

    public List<User> getMembers() {
        return members;
    }

    public void setMembers(List<User> members) {
        this.members = members;
        this.memberCount = members != null ? members.size() : 0;
    }

    public int getMemberCount() {
        return memberCount;
    }

    public void setMemberCount(int memberCount) {
        this.memberCount = memberCount;
    }

    // Utility methods
    public void addMember(User user) {
        if (members == null) {
            members = new ArrayList<>();
        }
        if (!members.contains(user)) {
            members.add(user);
            memberCount = members.size();
        }
    }

    public void removeMember(User user) {
        if (members != null) {
            members.remove(user);
            memberCount = members.size();
        }
    }

    public boolean isMember(int userId) {
        if (members == null) return false;
        return members.stream().anyMatch(u -> u.getUserId() == userId);
    }

    @Override
    public String toString() {
        return "Group{" +
                "groupId=" + groupId +
                ", groupName='" + groupName + '\'' +
                ", creatorId=" + creatorId +
                ", memberCount=" + memberCount +
                '}';
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Group group = (Group) o;
        return groupId == group.groupId;
    }

    @Override
    public int hashCode() {
        return Integer.hashCode(groupId);
    }
}