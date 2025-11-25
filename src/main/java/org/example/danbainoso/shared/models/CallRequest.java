package org.example.danbainoso.shared.models;

import java.io.Serializable;
import java.sql.Timestamp;

public class CallRequest implements Serializable {
    private static final long serialVersionUID = 1L;

    private int callId;
    private int callerId;
    private int receiverId;
    private CallType callType;
    private CallStatus status;
    private int duration; // in seconds
    private Timestamp startedAt;
    private Timestamp endedAt;

    // Transient fields
    private transient String callerName;
    private transient String receiverName;

    public enum CallType {
        VIDEO, AUDIO
    }

    public enum CallStatus {
        PENDING,    // Call initiated, waiting for answer
        ACCEPTED,   // Call accepted and ongoing
        REJECTED,   // Call rejected by receiver
        MISSED,     // Call not answered
        COMPLETED,  // Call ended normally
        FAILED      // Call failed due to error
    }

    // Constructors
    public CallRequest() {
        this.callType = CallType.VIDEO;
        this.status = CallStatus.PENDING;
        this.duration = 0;
        this.startedAt = new Timestamp(System.currentTimeMillis());
    }

    public CallRequest(int callerId, int receiverId, CallType callType) {
        this();
        this.callerId = callerId;
        this.receiverId = receiverId;
        this.callType = callType;
    }

    // Getters and Setters
    public int getCallId() {
        return callId;
    }

    public void setCallId(int callId) {
        this.callId = callId;
    }

    public int getCallerId() {
        return callerId;
    }

    public void setCallerId(int callerId) {
        this.callerId = callerId;
    }

    public int getReceiverId() {
        return receiverId;
    }

    public void setReceiverId(int receiverId) {
        this.receiverId = receiverId;
    }

    public CallType getCallType() {
        return callType;
    }

    public void setCallType(CallType callType) {
        this.callType = callType;
    }

    public CallStatus getStatus() {
        return status;
    }

    public void setStatus(CallStatus status) {
        this.status = status;
    }

    public int getDuration() {
        return duration;
    }

    public void setDuration(int duration) {
        this.duration = duration;
    }

    public Timestamp getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(Timestamp startedAt) {
        this.startedAt = startedAt;
    }

    public Timestamp getEndedAt() {
        return endedAt;
    }

    public void setEndedAt(Timestamp endedAt) {
        this.endedAt = endedAt;
    }

    public String getCallerName() {
        return callerName;
    }

    public void setCallerName(String callerName) {
        this.callerName = callerName;
    }

    public String getReceiverName() {
        return receiverName;
    }

    public void setReceiverName(String receiverName) {
        this.receiverName = receiverName;
    }

    // Utility methods
    public boolean isPending() {
        return status == CallStatus.PENDING;
    }

    public boolean isActive() {
        return status == CallStatus.ACCEPTED;
    }

    public boolean isEnded() {
        return status == CallStatus.COMPLETED ||
                status == CallStatus.REJECTED ||
                status == CallStatus.MISSED ||
                status == CallStatus.FAILED;
    }

    public String getFormattedDuration() {
        int hours = duration / 3600;
        int minutes = (duration % 3600) / 60;
        int seconds = duration % 60;

        if (hours > 0) {
            return String.format("%d:%02d:%02d", hours, minutes, seconds);
        } else {
            return String.format("%d:%02d", minutes, seconds);
        }
    }

    @Override
    public String toString() {
        return "CallRequest{" +
                "callId=" + callId +
                ", callerId=" + callerId +
                ", receiverId=" + receiverId +
                ", callType=" + callType +
                ", status=" + status +
                ", duration=" + duration +
                '}';
    }
}