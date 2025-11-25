package org.example.danbainoso.shared;

import org.example.danbainoso.shared.models.CallRequest;

import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;

public interface VideoService extends Remote {

    /**
     * Initiate a video/audio call
     * @param callerId Caller user ID
     * @param receiverId Receiver user ID
     * @param callType VIDEO or AUDIO
     * @return CallRequest object or null if failed
     */
    CallRequest initiateCall(int callerId, int receiverId, CallRequest.CallType callType) throws RemoteException;

    /**
     * Accept an incoming call
     * @param callId Call ID
     * @return true if accepted successfully
     */
    boolean acceptCall(int callId) throws RemoteException;

    /**
     * Reject an incoming call
     * @param callId Call ID
     * @return true if rejected successfully
     */
    boolean rejectCall(int callId) throws RemoteException;

    /**
     * End an ongoing call
     * @param callId Call ID
     * @param duration Call duration in seconds
     * @return true if ended successfully
     */
    boolean endCall(int callId, int duration) throws RemoteException;

    /**
     * Get call by ID
     * @param callId Call ID
     * @return CallRequest object or null
     */
    CallRequest getCallById(int callId) throws RemoteException;

    /**
     * Get pending calls for a user
     * @param userId User ID
     * @return List of pending calls
     */
    List<CallRequest> getPendingCalls(int userId) throws RemoteException;

    /**
     * Get call history for a user
     * @param userId User ID
     * @param limit Maximum number of records
     * @return List of call history
     */
    List<CallRequest> getCallHistory(int userId, int limit) throws RemoteException;

    /**
     * Check if user is in a call
     * @param userId User ID
     * @return CallRequest if user is in call, null otherwise
     */
    CallRequest getActiveCall(int userId) throws RemoteException;
}