# Confess 6.1 — release notes

Version 6.1.0 (versionCode 29).

## Play Store · "What's new" (paste as-is · en-IN · under 500 characters, no emoji)

<en-IN>
What's new in Confess 6.1

- Share with friends: your own invite card for WhatsApp, Instagram and more. You stay anonymous unless you add your alias.
- Stories skip what you've already seen.
- A brighter Confess Map that turns and tilts with your phone, and Find me works every time.
- Books and your profile have a fresh new look.
- Updates download in the background while you keep using Confess.
- Lots of fixes and polish.
</en-IN>

## Full changelog

### New
- **Share with friends.** On the Me page, between Settings and Arrange this page.
  - **Your own card:** your avatar and invite code (CONF-XXXXX), shared as a picture with a short message and link.
  - **Anonymous by default:** "Show my @alias on the card" is off every time; turn it on only if you want friends to find you.
  - **Straight to your apps:** WhatsApp and Instagram buttons (when installed), Copy link, or More for anywhere else.
  - **Friends joined:** see how many friends joined with your code. We never tell anyone who.
- **Look around on the Confess Map.** Tap the compass: the map turns as you turn and tilts as you raise your phone. Nothing is sent; it stops when you leave the map.
- **In-app updates.** New versions download in the background while you keep using Confess, with a progress bar and a Restart button when ready. Important updates open Google Play's update screen.
- **Share usage stats.** Anonymous counts of which features are used (never what you write, your alias or your location) help us improve Confess. Turn it off in Settings → Lock & privacy.

### Improved
- **Stories, like Instagram:** after someone's new stories, the next person with something new plays; people you've seen fully are skipped, and they move after the new ones in the tray.
- **Confess Map colours:** violet night, teal water with glowing shores, green parks, amber main roads and plum 3D buildings.
- **Mini map:** the Me page card now shows your own avatar pin (while you're on the map).
- **Books:** a new header with Letty, a richer Continue reading card with Resume, the gliding Library / Updated / New selector, shimmering placeholders while loading, and more colourful covers from the affiliated writers.
- **Aura & about:** a compact, left-aligned page — your avatar, alias and about line in one card, with the most useful things first.
- **Whispers:** opens instantly with your chats from last time while new ones load quietly; skeleton rows instead of a spinner the first time.
- **Bottom bar settings:** the tab picker matches the other selectors, and two tabs side by side share one bubble.
- **Glass slider:** a light tick at each step.
- **Community guidelines:** updated for Books, Whispers, the Confess Map, Letty, affiliated writers, invites and your data. Everyone sees the update once.
- **Security:** Google Play Integrity checks now run at sign-in and for sensitive actions.

### Fixed
- Find me on the Confess Map only moved the map the first time.
- On the map, switching from Whispers or Letty to another tab could leave the selection bubble half outside the bar.
- "WHISPERS" could spill out of its bubble on the docked bottom bar.
- The Books tab selector could stay on the old tab after picking a new one.
- In Settings → Bottom bar, all three extra tabs could look picked, and "Whispers" could overflow its button.
- Swipeable confessions in the feed could leave a big gap under a short card or cut off a tall one.

### Behind the scenes (server)
- Migration **0041_invites** (`sql/0041_invites.sql`): invite codes and who-invited-whom. Deploy order: SQL → server → app.
- One-off `sql/ops_house_writer_covers.sql`: varied covers for the affiliated writers' existing books.
- New settings: `ANDROID_MIN_VERSION_CODE` (forces an update below it), `INVITE_LINK_BASE`, `PLAY_INTEGRITY_REQUIRE_LICENSED`, `PLAY_INTEGRITY_BLOCK_PLAY_PROTECT_RISK`. Set `PLAY_INTEGRITY_MODE` / `PLAY_INTEGRITY_SENSITIVE_MODE` to `report`.
- `python -m app.tools.integrity_stats` shows Play Integrity setup and daily verdicts.

### Store listing
- Feature graphic and screenshots: to make (suggested: Share with friends card · colourful map · Books · Stories).
- **Data safety, before publishing:**
  - App activity → App interactions: collected (analytics), not shared, optional (Share usage stats).
  - Device or other IDs: collected (Firebase app instance ID for analytics), not shared.
  - Keep the 6.0 entries (approximate location, date of birth, optional phone number).
- **Privacy policy (website):** add analytics, invite codes / install referrer, and Play Integrity.
- **Website guidelines:** copy the new community guidelines to `src/content/guidelines.ts`.
