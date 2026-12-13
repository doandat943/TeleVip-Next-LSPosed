package com.magiii.televipnext.features.ai.actions;

import com.magiii.televipnext.features.ai.core.AiTaskSlot;

/**
 * Portable, JSON-serializable AI Action template (built-in or user-defined).
 */
public final class AiAction {

    public static final String SCOPE_MESSAGE = "message";
    public static final String SCOPE_MEDIA = "media";
    public static final String SCOPE_ALL = "all";

    public String id;
    public String title;
    public String description;
    public String systemPrompt;
    public String userPromptTemplate;
    public String scope;
    public String taskSlotId;
    public boolean builtin;
    public boolean enabled = true;
    public boolean supportsWebSearch = false;

    public AiAction() {}

    public AiAction(
            String id,
            String title,
            String description,
            String systemPrompt,
            String userPromptTemplate,
            String scope,
            AiTaskSlot slot,
            boolean builtin,
            boolean enabled,
            boolean supportsWebSearch) {
        this.id = id;
        this.title = title;
        this.description = description;
        this.systemPrompt = systemPrompt;
        this.userPromptTemplate = userPromptTemplate;
        this.scope = scope;
        this.taskSlotId = slot != null ? slot.id : AiTaskSlot.DEFAULT_CHAT.id;
        this.builtin = builtin;
        this.enabled = enabled;
        this.supportsWebSearch = supportsWebSearch;
    }

    public AiAction copy() {
        AiAction c = new AiAction();
        c.id = id;
        c.title = title;
        c.description = description;
        c.systemPrompt = systemPrompt;
        c.userPromptTemplate = userPromptTemplate;
        c.scope = scope;
        c.taskSlotId = taskSlotId;
        c.builtin = builtin;
        c.enabled = enabled;
        c.supportsWebSearch = supportsWebSearch;
        return c;
    }

    public void normalize() {
        id = id != null ? id.trim() : "";
        title = title != null ? title.trim() : "";
        if (title.isEmpty()) title = "Custom Action";
        description = description != null ? description.trim() : "";
        systemPrompt = systemPrompt != null ? systemPrompt.trim() : "";
        userPromptTemplate = userPromptTemplate != null ? userPromptTemplate.trim() : "";
        if (userPromptTemplate.isEmpty()) {
            userPromptTemplate = "{{text}}";
        }
        if (!SCOPE_MESSAGE.equals(scope)
                && !SCOPE_MEDIA.equals(scope)
                && !SCOPE_ALL.equals(scope)) {
            scope = SCOPE_MESSAGE;
        }
        taskSlotId = resolveTaskSlot().id;
    }

    public AiTaskSlot resolveTaskSlot() {
        if (taskSlotId == null || taskSlotId.trim().isEmpty()) return AiTaskSlot.DEFAULT_CHAT;
        String key = taskSlotId.trim();
        for (AiTaskSlot s : AiTaskSlot.values()) {
            if (s.id.equalsIgnoreCase(key) || s.name().equalsIgnoreCase(key)) return s;
        }
        return AiTaskSlot.DEFAULT_CHAT;
    }

    public boolean matchesScope(String targetScope) {
        if (targetScope == null || targetScope.isEmpty() || SCOPE_ALL.equals(scope)) {
            return true;
        }
        return targetScope.equals(scope);
    }
}
