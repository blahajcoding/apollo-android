# Changelog

The section of a version becomes its release notes, which the app shows before updating.

## 0.2.0

- Tapping a chat photo opens a full-screen uncropped viewer with download and share (view-once photos stay non-downloadable and non-shareable)
- Predictive back animations when going back after switching tabs
- Edit and report events, vote on and report stories, report messages and profiles, and unfriend from profiles
- Send and open view-once photos, search and send animated GIFs (built-in Noto emoji + optional Giphy API key), @mentions, and delivery/read receipts
- Mark notifications opened/read and clear notifications
- Send weekly Blasts to friends from Home
- Server-side sign-out revocation, permanent account deletion with confirmation, and gated phone status / music support
- Profile action buttons now sit below the friends counter so names have full width, with Material 3 Expressive styling
- Story editor toolbars automatically fade out when dragging a sticker near them
- Tapping an incoming friend request opens the requester's profile while keeping Accept and Decline buttons independent
- Subtle Material 3 Expressive micro-interaction animations for story transitions, story voting, and chat reaction chips
- Fixed large top headers on Events, Search, and Notifications not re-expanding when scrolling back to the top
- Friend requests are no longer pinned above results while actively searching for people
- Modal bottom sheets (including New chat) now use a single coherent Material 3 bottom sheet layout without the extra top gap or redundant close button
- Camera and other vertically-opening popups now preview and dismiss downwards during predictive back gestures
- Fixed story viewer leaking into the general stories feed when viewing pinned stories, profile stories, or stories shared in chat
- Fixed message reply wire format (replyTo) and view-once photo wire format (base64 JPEG snap)

## 0.1.2

- Videos in stories keep their shape instead of being stretched
- Text on a story wraps to fit again when you resize it with your fingers
- Apollo tells you about new versions and installs them for you, also under Settings, About

## 0.1.1

- First public version
