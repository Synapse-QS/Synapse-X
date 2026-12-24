# Synapse-X server wiring ledger

Branch `19-12-2026` @ 634aa26, audited 2026-12-23. Backend: Supabase
project `vjohcdcoeuxjderhjarz` (Naruto's server, verified 2026-12-23: 95 public tables, 101 routines, RLS on all public tables, buckets incl. posts/avatars/covers/chat-attachments/group-avatars/reels/story-media). NOTE: repo/CI previously pinned a different ref `apqvyyphlrtmuyjnzmuq`; app config moved to Naruto's server, org secret values must be updated by org admin + Firebase/Gemini/
OneSignal/LiveKit. This ledger is code-side evidence; live-schema comparison
and device/second-account proof are separate states.

## Wired to server (repository/datasource evidence in app + shared)

- Auth: email + Google sign-in/up, passkeys (PasskeyRepositoryImpl, Credential
  Manager), account delete via Edge Function `delete-account`.
- Feed/posts: `posts` (42 call sites), paging, create/edit/delete, scheduled
  posts (`scheduled_posts`), polls (`poll_votes`), reactions (`reactions`,
  `post_likes`), reshares, favorites, reports (`post_reports`, `reports`,
  `user_reports`), view counters via RPC `increment_post_views` /
  `increment_comment_views`.
- Comments: threaded reply posts in `posts`, RPC `get_thread_usernames`;
  pin/hide now write `posts.is_pinned` / `posts.is_hidden` (migration
  `supabase/migrations/202612230001_comment_pin_hide.sql`, not yet applied).
- Stories: `stories`, `story_views`, `story_reactions`. Reels: `reels`,
  `reel_comments`, `reel_interactions`, `reel_reports`, upload handler + tab.
- Chat/groups/E2EE: `chats`, `chat_participants`, `messages`,
  `message_reactions`, `chat_participant_settings`, `user_deleted_messages`,
  `group_join_requests`, Signal keys (`user_public_keys`,
  `signal_identity_keys`, RPC `claim_one_time_pre_key`), group RPCs
  (invite/approve/decline/remove/admin/privacy/info/delete/disappearing),
  RPC `get_chat_inbox_summaries`, realtime postgresChanges + presence channel.
- Calls: WebRTC + Supabase signaling, RPC `end_call`,
  `expire_stale_call_sessions`, TURN credentials Edge Function
  (BuildConfig.TURN_FUNCTION_NAME). Bluetooth/wired audio routes are disabled
  rows in the audio sheet (not selectable), earpiece/speaker work.
- Echo rooms: RPCs `get_echo_lobby`, `create_echo_room`, `join_echo_room`,
  `leave_echo_room`, `echo_room_heartbeat`, `end_echo_room`,
  `set_echo_participant_role`, `set_echo_hand_raised`, `get_echo_room`,
  `expire_echo_rooms`; LiveKit token Edge Function `livekit-token`.
- Social graph: `follows`, `blocks`, `muted_users`, RPCs `get_follow_status`,
  `request_follow`, `unfollow_user`, `get_pending_follow_requests`,
  `set_profile_privacy`, `get_profile_badge_types`, `public_profiles` view.
- Profile: `users`, `usernames`, `profile_history`, `cover_image_history`,
  `user_identities`, `user_preferences`, `user_presence`, `user_devices`.
- Notifications: `notifications`, `notification_preferences`,
  `notification_analytics`, FCM + OneSignal.
- Search: `posts`, `hashtags`, `news_articles`, RPC `get_trending_hashtags`.
- Business: `business_accounts` (create/monetization/verification);
  analytics now computed from real `posts` rows; revenue reports honest zeros
  (no payout table exists yet — previously invented mock numbers).
- Media/storage buckets: `posts`, `avatars`, `covers`, `chat-attachments`,
  `group-avatars`; signed/authenticated URLs, S3-compatible upload path.
- AI: Gemini + Edge Function invoke in AiRepositoryImpl; Anthropic/OpenAI/
  OpenRouter repositories exist for user-supplied API keys (settings dialog).
  No Syra account code found in app/shared (README concept only).
- Settings backup: `settings_backups`; app version check: `app_versions`;
  feedback: `feedback`.

## Tables referenced (43+)

posts, users, chats, chat_participants, messages, message_reactions,
chat_participant_settings, user_deleted_messages, group_join_requests,
comments (shared SupabaseCommentRepository), stories, story_views,
story_reactions, reels, reel_comments, reel_interactions, reel_reports,
notifications, notification_preferences, notification_analytics, follows,
blocks, muted_users, favorites, reshares, reactions, post_likes, poll_votes,
scheduled_posts, reports, post_reports, user_reports, feedback, usernames,
profile_history, cover_image_history, user_preferences, user_identities,
user_presence, user_devices, user_public_keys, signal_identity_keys,
business_accounts, hashtags, news_articles, public_profiles (view),
app_versions, settings_backups.

## RPCs referenced (35+)

get_follow_status, request_follow, unfollow_user, get_pending_follow_requests,
set_profile_privacy, get_profile_badge_types, increment_post_views,
increment_comment_views, end_call, expire_stale_call_sessions,
get_chat_inbox_summaries, get_thread_usernames, update_group_disappearing_mode,
set_group_member_admin, remove_group_member, update_group_message_permission,
rotate_group_invite_code, approve_group_join_request,
decline_group_join_request, resolve_group_invite,
request_group_join_by_invite, update_group_info, update_group_privacy,
delete_group, get_trending_hashtags, claim_one_time_pre_key, get_echo_lobby,
create_echo_room, join_echo_room, leave_echo_room, echo_room_heartbeat,
end_echo_room, set_echo_participant_role, set_echo_hand_raised, get_echo_room,
expire_echo_rooms.

## Edge Functions referenced

delete-account, livekit-token, TURN credential function (name from
BuildConfig.TURN_FUNCTION_NAME), AI function invoked from AiRepositoryImpl.

## Known gaps / blockers

- No `supabase/` migrations in repo before this change; Migrations 202612230001 (pin/hide) and 202612230002 (badge RPC + realtime publication on 42 tables, replica identity full) were APPLIED to vjohcdcoeuxjderhjarz and verified 2026-12-23
- GitHub Actions: no runs/workflows visible via public API for this fork;
  Actions may need enabling in repo Settings by an admin. Build workflow
  runner changed to ubuntu-latest for all branches (was Blacksmith/self-hosted
  for non-19-12-2026 branches).
- Release signing keystore is committed in repo with passwords in
  app/build.gradle — rotate before public release (owner decision).
- Revenue/payouts: no server table; UI shows zeros until a payout system is
  designed. Syra AI account: README concept, no code.


## X-style round 2026-12-24 (branch muse/synapse-x-x-design)
- Bottom icon nav Home/Search/Syra/Notifications(badge)/Messages(badge); top Home/Reels/Notifications tab bar removed. Reels reachable from profile media, Stories in feed. Live Spaces (Echo Rooms) from header mic + drawer + inbox Echo tab; host/speaker/listener + LIVE badge in lobby. DM voice/video call buttons in chat header (WebRTC + Supabase signaling, turn-credentials function ACTIVE); device/second-account proof pending, TURN relay limits apply.
- Avatar drawer: Profile, Premium, Calls (inbox Calls tab), Communities, History (bookmarks from favorites), Lists, Spaces, Follower requests (LockProfile), Creator Studio (BusinessPlatform analytics), Syra chat, Settings, Help (domain terms/privacy), theme toggle.
- New server tables user_lists/user_list_members/communities/community_members with RLS + realtime (migration 202612240001). Premium tier column on synapse_plus_subscriptions (202612240002); showcase screen shows real subscription state. Manual Vodafone Cash payment requests table + admin review RPC (202612240003): pending -> admin approve grants tier+expiry+verified, reject otherwise. No automatic payment verification.
- Blockers: livekit-token Edge Function not deployed on this project (Echo audio transport may fail until LiveKit keys/function), Syra replies blocked on Gemini key permission, domain pages 404 until CNAME/Vercel, Kashier merchant pending (manual payment meanwhile).
