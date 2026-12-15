# Cross-Device Queue Sync — Spike Findings

**Date:** 2026-12-14  
**Status:** Spike complete — recommendation: **NO-GO** for immediate implementation  
**Scope:** Investigate feasibility of syncing playback queue across user's own devices (phone ↔ tablet ↔ desktop)

## Executive Summary

Cross-device queue sync (same user, multiple devices) is technically feasible using the existing Listen Together infrastructure, but **not recommended** for immediate implementation due to:
1. High complexity vs. user benefit (most users have 1 primary device)
2. Conflict resolution edge cases (offline edits, diverged queues)
3. No backend infrastructure for account-based sync (Listen Together is room-based, ephemeral)

**Recommendation:** Defer. Revisit if:
- User telemetry shows significant multi-device usage
- Backend account sync infrastructure is built for other features
- Listen Together protocol evolves to support account-based rooms

## Synced State Definition

Based on Listen Together's `RoomState` proto and `PlaybackSync` patterns:

### Core State (must sync)
- **Queue IDs/order**: List of mediaIds in playback order
- **Current index**: Which queue item is active
- **Position**: `positionMs` within current track
- **Play state**: `isPlaying` (play/pause)
- **Shuffle/repeat**: Modes affecting traversal

### Optional State (nice to have)
- **Volume**: Per-device preference, probably NOT sync (user may want different volumes)
- **Audio quality**: Per-device network dependent, NOT sync
- **Crossfade settings**: Per-device, NOT sync

### Current Listen Together Implementation

From `listentogether.proto`:
```proto
message RoomState {
  string room_code = 1;
  string host_id = 2;
  repeated UserInfo users = 3;
  TrackInfo current_track = 4;
  bool is_playing = 5;
  int64 position = 6;
  int64 last_update = 7;
  float volume = 8;
  repeated TrackInfo queue = 9;
  uint64 revision = 10;
}
```

From `ListenTogetherManager.applyPlaybackState()`:
- Host is authoritative
- Guests apply host's state with position tolerance (±1500ms drift correction)
- Queue is replaced wholesale on host changes
- Revision counter prevents stale updates

## Conflict Resolution

### Recommended: Host-Wins with Position Tolerance

**Rule:** Most recently active device becomes "host". Other devices follow.

**Justification from Listen Together:**
- Listen Together uses host-authoritative model successfully
- Position tolerance window (±1.5s) prevents constant seeking due to clock skew/network latency
- Revision numbers ensure monotonic state progression

**Position tolerance details:**
- If |localPosition - hostPosition| < 1500ms: apply rate adjustment (slight playback speed change) or ignore
- If drift > 1500ms: seek to host position
- If paused: sync position exactly on resume

### Edge Cases

**Diverged queues (both devices edited offline):**
- Last-writer-wins by timestamp
- Losing device's queue replaced entirely (may be surprising)
- Mitigation: Show "Queue synced from [Device]" notification

**Clock skew:**
- Use server time (Listen Together's `ServerClock`) not device time
- For account sync, need NTP or server timestamp in payload

**Offline peer:**
- Device offline >5min: considered inactive, remove from sync group
- On reconnect: full state snapshot requested (like Listen Together join)

## Transport Options

### Option A: Extend Listen Together Protobuf Channel

**How:** Create account-based rooms (device IDs as users), reuse WebSocket + proto.

**Pros:**
- Reuses battle-tested sync logic (host-wins, position tolerance, revision)
- Existing `MessageCodec`, `PlaybackSync`, reconnection logic
- Server already handles queue state

**Cons:**
- Listen Together server is room-based, ephemeral (rooms deleted when empty)
- Need persistent account rooms (backend changes required)
- WebSocket always-on connection drains battery
- Coupling personal sync to group-listening feature (different UX)

**Effort:** Medium (3-4 weeks) + backend work

### Option B: MediaSession Cross-Device

**How:** Use Android MediaSession + nearby devices / Google Cast groups.

**Pros:**
- OS-level integration
- Works offline (Bluetooth/WiFi Direct)
- Battery efficient

**Cons:**
- Android-only (no iOS/desktop)
- Limited to nearby devices (not cloud sync)
- MediaSession API not designed for queue sync (playback state only)
- No position sync guarantees

**Effort:** High (6+ weeks), platform limitations

### Option C: Firebase / Cloud Backend

**How:** Firestore/Realtime DB for state sync, FCM for wakeups.

**Pros:**
- True cloud sync (devices anywhere)
- Offline queue with conflict resolution
- Scales to many devices

**Cons:**
- New backend infrastructure (cost, maintenance)
- Privacy concerns (listening history in cloud)
- Offline-first complexity (CRDTs?)
- Battery (persistent listener)

**Effort:** Very High (8+ weeks) + ongoing costs

## Failure Modes

### Diverged Queues
**Scenario:** Phone and tablet both offline, user edits queues differently, both reconnect.  
**Impact:** One queue lost.  
**Mitigation:** Host-wins, notify user, keep losing queue as "recently replaced" backup?

### Clock Skew
**Scenario:** Device clocks differ by minutes.  
**Impact:** Position sync jumps unexpectedly.  
**Mitigation:** Use server timestamp, not device time. Listen Together already does this.

### Offline Peer
**Scenario:** Tablet offline for days, phone keeps playing.  
**Impact:** Tablet queue stale on reconnect.  
**Mitigation:** Full resync on reconnect, grace period (Listen Together uses 10min).

### Network Partitions
**Scenario:** Devices on different WiFi networks, sync server unreachable.  
**Impact:** Local playback continues, sync resumes when reconnected.  
**Mitigation:** Offline-first: local queue authoritative until sync resumes.

## Estimated Implementation Tasks (if GO)

Assuming Option A (extend Listen Together):

1. **Backend:** Account-based persistent rooms (2 weeks)
   - User authentication tied to rooms
   - Room persistence (don't delete on empty)
   - Device registry per user

2. **Client:** Device sync mode (2 weeks)
   - Auto-join account room on login
   - Host election (most recent activity)
   - Queue sync UI (show synced devices)

3. **Client:** Conflict handling (1 week)
   - Offline edit detection
   - Merge notifications
   - Queue backup/restore

4. **Testing:** Multi-device scenarios (1 week)
   - Offline divergences
   - Clock skew
   - Rapid device switching

**Total:** 6 weeks client + 2 weeks backend = 8 weeks

## Go/No-Go Criteria

**GO if:**
- Telemetry shows >20% users with 2+ active devices weekly
- Backend account system built for other features (profile, playlists)
- Listen Together protocol adds account room support

**NO-GO if (current):**
- No multi-device usage data
- No account backend
- Listen Together rooms ephemeral by design

## Evidence That Would Flip Decision

1. **User requests:** Multiple GitHub issues requesting phone↔tablet sync
2. **Telemetry:** Analytics showing users switching devices mid-playlist
3. **Backend:** Account system launched for cloud playlists/backup
4. **Listen Together evolution:** Protocol supports persistent account rooms

## References

- Listen Together proto: `app/src/main/proto/listentogether.proto`
- Sync logic: `ListenTogetherManager.applyPlaybackState()`
- Position tolerance: `ListenTogetherManager` (1500ms drift threshold)
- Host-wins model: `RoomState.revision` counter

## Conclusion

Cross-device queue sync is a **nice-to-have** with high implementation cost and moderate user benefit. The existing Listen Together infrastructure proves the sync model works, but extending it to account-based persistent sync requires backend investment disproportionate to demand.

**Recommendation: NO-GO** for now. Focus on single-device excellence (Tasks 1-17) first. Revisit when multi-device demand is proven or account backend exists.
