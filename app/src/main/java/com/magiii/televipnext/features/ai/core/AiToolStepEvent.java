package com.magiii.televipnext.features.ai.core;

/**
 * Live tool execution trace event emitted to {@link AiStreamListener#onToolStep(AiToolStepEvent)}
 * so the chat UI can display interactive status pills (running / done / error) with inspectable output.
 */
public final class AiToolStepEvent {

    public enum Status {
        RUNNING,
        DONE,
        ERROR
    }

    public final String stepId;
    public final String toolName;
    public final String summary;
    public final Status status;
    public final String outputText;

    public AiToolStepEvent(String stepId, String toolName, String summary, Status status, String outputText) {
        this.stepId = stepId != null ? stepId : "";
        this.toolName = toolName != null ? toolName : "";
        this.summary = summary != null ? summary : "";
        this.status = status != null ? status : Status.RUNNING;
        this.outputText = outputText != null ? outputText : "";
    }
}
