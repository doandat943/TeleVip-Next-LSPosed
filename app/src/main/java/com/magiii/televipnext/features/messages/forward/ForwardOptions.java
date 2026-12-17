package com.magiii.televipnext.features.messages.forward;

/**
 * Immutable context carrying target peer, scheduling, reply, attribution, and delivery flags
 * across the copy-forward pipeline so collaborators do not thread 12+ loose arguments.
 */
final class ForwardOptions {

    final Object smh;
    final int account;
    final long peer;
    final boolean forwardFromMyName;
    final boolean hideCaption;
    final boolean notify;
    final int scheduleDate;
    final int scheduleRepeat;
    final Object replyToTopMsg;
    final long monoForumPeer;
    final boolean allowServerMediaRef;
    final boolean allowFallbackPhotoSize;
    final ForwardAttributionFormatter.Config attrConfig;

    ForwardOptions(
            Object smh,
            int account,
            long peer,
            boolean forwardFromMyName,
            boolean hideCaption,
            boolean notify,
            int scheduleDate,
            int scheduleRepeat,
            Object replyToTopMsg,
            long monoForumPeer,
            boolean allowServerMediaRef,
            boolean allowFallbackPhotoSize,
            ForwardAttributionFormatter.Config attrConfig) {
        this.smh = smh;
        this.account = account;
        this.peer = peer;
        this.forwardFromMyName = forwardFromMyName;
        this.hideCaption = hideCaption;
        this.notify = notify;
        this.scheduleDate = scheduleDate;
        this.scheduleRepeat = scheduleRepeat;
        this.replyToTopMsg = replyToTopMsg;
        this.monoForumPeer = monoForumPeer;
        this.allowServerMediaRef = allowServerMediaRef;
        this.allowFallbackPhotoSize = allowFallbackPhotoSize;
        this.attrConfig = attrConfig;
    }

    ForwardOptions withAllowServerMediaRef(boolean value) {
        if (this.allowServerMediaRef == value) return this;
        return new ForwardOptions(
                smh, account, peer, forwardFromMyName, hideCaption, notify,
                scheduleDate, scheduleRepeat, replyToTopMsg, monoForumPeer,
                value, allowFallbackPhotoSize, attrConfig);
    }

    ForwardOptions withAllowFallbackPhotoSize(boolean value) {
        if (this.allowFallbackPhotoSize == value) return this;
        return new ForwardOptions(
                smh, account, peer, forwardFromMyName, hideCaption, notify,
                scheduleDate, scheduleRepeat, replyToTopMsg, monoForumPeer,
                allowServerMediaRef, value, attrConfig);
    }

    ForwardOptions withAttrConfig(ForwardAttributionFormatter.Config value) {
        if (this.attrConfig == value) return this;
        return new ForwardOptions(
                smh, account, peer, forwardFromMyName, hideCaption, notify,
                scheduleDate, scheduleRepeat, replyToTopMsg, monoForumPeer,
                allowServerMediaRef, allowFallbackPhotoSize, value);
    }

    ForwardOptions withDelivery(boolean allowRef, boolean allowFallbackPhoto) {
        if (this.allowServerMediaRef == allowRef && this.allowFallbackPhotoSize == allowFallbackPhoto) {
            return this;
        }
        return new ForwardOptions(
                smh, account, peer, forwardFromMyName, hideCaption, notify,
                scheduleDate, scheduleRepeat, replyToTopMsg, monoForumPeer,
                allowRef, allowFallbackPhoto, attrConfig);
    }
}
