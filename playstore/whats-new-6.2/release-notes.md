# Confess 6.2 — release notes

Version 6.2.0 (versionCode 30). Set both in `app/build.gradle.kts` before building.

## Play Store · "What's new" (paste as-is · en-IN · under 500 characters, no emoji)

<en-IN>
What's new in Confess 6.2

- Your Journey: a small task every day for four weeks, with points. Rewards are coming soon.
- Stories get stickers: polls, questions, countdowns and more, plus your city.
- Like and reply to stories, and share confessions and books to your story.
- Anyone can Whisper you now, with message requests.
- Super dark mode, with a swipe-right menu.
- A fresh feed and notifications.
</en-IN>

## Full changelog

### New
- **Your Journey.** Four weeks, one task unlocking each day, for new and existing members.
  - **Points:** each task has points, a full week adds 50, all four weeks add 200 more.
  - **Checked by the server:** tasks count only when you actually do them (likes, follows, stories, books and more). There's nothing to tap to claim.
  - **Catch up:** any task can be done during its week; daily check-ins count only on their day.
  - **Where:** a today's-task pill on the feed, a progress card on the Me page and in Settings, and the Journey screen.
  - **Rewards, coming soon:** coupons from brands. Points are not money and can't be cashed out, and the app says so.
- **Leaving the app:** Back on the feed asks before closing, and reminds you of today's task if it's still open.
- **Story stickers.** Up to 5 interactive stickers on one story, one of each kind: poll, slider, question, countdown, Add yours and reactions.
  - **Location sticker:** your city only, in four looks.
  - **Vibes panel:** a new colourful sticker panel. Stickers you've used slide to the end.
  - **Live preview:** while you edit a sticker, it updates on the story as you type.
- **Share to your story.** "Add to story" on any confession card, and "Share to your story" on a book. Viewers tap it to open the confession or book. If it's deleted or hidden, it shows as no longer available.
- **Like and reply to stories.** Tap the heart to like, or hold it for more reactions. Replies go privately to the writer's Whispers, quoting the story.
- **Whispers for everyone.** Messaging is on for all. If the other person doesn't follow you, your first message arrives as a request they can accept or decline.
- **Super dark mode.** Pure black, with near-black cards and soft white text.
  - **Bright light:** in sunlight it steps aside so you can read, and comes back when it's dimmer.
  - **Dark room:** if it's dark around you, Confess offers to turn it on (at most once a day).
  - **Night-sky switch:** turning it on or off plays a short scene: the moon goes behind clouds, or comes out again.
- **Side menu.** Swipe right on the feed for every page, quick settings (super dark, appearance, notifications, messages, security, bottom bar) and today's task.
- **Tips on the screen.** The first time you open a screen after an update, its new features are pointed out right there. There's no separate page to read.
- **What's new.** The full list for each update, from the side menu and Settings.
- **Crash reports.** When Confess crashes or runs slow, it can send the technical details so we can fix it. Never your words, alias or location. Switch it off in Settings → Lock & privacy → Send crash reports.

### Improved
- **Feed header:** the Confess mark in the middle with a hand-written "Confess" that writes itself on opening. Everyone / Following moved into its menu, and search is on the left. There's a new bell, an amber glow, and wider cards.
- **Notifications:** a calmer new design.
- **Close friends:** a redesigned screen, in the style of Books and Whispers.
- **Story rings:** your own story shows the coloured ring, and Close friends stories show a green ring everywhere, on profiles and cards too.
- **Stories row:** bigger circles and more room under the top bar.
- **Pull to refresh:** a spring feel with no vibration, no jitter, an amber glow in the gap, and it no longer goes under the camera notch.

### Fixed
- Swipeable confessions could keep the old card colour after changing the paper tone.
- The sticker panel could leave a gap after used stickers moved.

### Behind the scenes (server)
- Migration **0042** (`sql/0042_story_canvas.sql`): stories with up to 5 stickers and their responses. If an older 0042 was applied, run `sql/0042_story_canvas.down.sql` first (it handles both versions), then the new 0042.
- Migration **0043** (`sql/0043_journey.sql`): the Journey (`journey_progress`, `journey_tasks`).
- New endpoint `GET /api/v2/journey`.
- Deploy order: SQL 0042 → 0043 → server → app. No new settings.

### App setup
- Firebase Crashlytics and Performance Monitoring added (plugins in Gradle). If Gradle sync fails on the Performance plugin with AGP 9.5, remove only its two plugin lines.
- `app/src/main/assets/whats_new.json`: the 6.2 notes for the in-app What's new list. A release build warns if a versionCode has no entry.

### Store listing
- **Feature graphic:** feature-graphic.png (1024×500) · feature-graphic@2x.png
- **Screenshots (1080×1920):** screenshot-01-journey.png · screenshot-02-story-stickers.png · screenshot-03-like-and-reply.png · screenshot-04-share-to-story.png · screenshot-05-whispers-requests.png · screenshot-06-super-dark.png · screenshot-07-side-menu.png · screenshot-08-fresh-feed.png
- **Data safety, before publishing:**
  - App info and performance → Crash logs: collected, not shared, optional (Send crash reports).
  - App info and performance → Diagnostics: collected, not shared, optional.
  - Keep the 6.0 and 6.1 entries.
- **Privacy policy (website):** add Crashlytics and Performance Monitoring, and say that the Journey's points aren't money.
