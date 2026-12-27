# Confess 6.3: release notes

Version 6.3.0 (versionCode 31). Already set in `app/build.gradle.kts`.

## Play Store "What's new" (paste as it is, en-IN, under 500 characters, no emoji)

<en-IN>
What's new in Confess 6.3

- Say it out loud: voice confessions, up to 2 minutes.
- Write to a stranger. One reader, one answer.
- Seal your words for later, or keep them only on your phone.
- Groups in Whispers, with a new name and face for you.
- New avatars, and more ways to make your own.
- A new look: Home is a valley that changes with the hour.
- Pick one mood to read, and translate confessions.
</en-IN>

**If voices aren't switched on yet when the app goes live** (no `VOICE_KEY` on the server), take out the first line, the "Say it out loud" entry in `whats_new.json` and `screenshot-02-voice.png`.

## Full changelog

### New
- **Voice confessions.** On an empty page, tap "Say it instead" and talk for up to 2 minutes.
  - **Before the first one:** Confess says once, clearly, that people may recognise your voice and that nobody checks a recording first. You agree, then you record.
  - **How it's kept:** locked on our side. Deleting the confession removes the recording; a reported one is kept for 180 days.
  - **Limits:** 5 a day. Two reports hide a voice until the team has listened.
- **Where should it go?** Before a confession leaves, choose:
  - **Everyone,** as before.
  - **Later:** sealed for 1 month, 6 months or 1 year, for you alone or as a confession on its day. Until then not even you can read it.
  - **A stranger:** one person gets it and can answer once. Neither of you learns who the other is. One letter a day. You get letters from strangers only once you write one or switch it on.
  - **Only me:** it never leaves your phone.
- **Letter box.** On the Me page: letters from and to strangers, sealed ones, opened ones, and those only you have.
- **Groups in Whispers.** Talk around a fire with up to 50 people.
  - **A new name and face** in every group, unless you choose your own.
  - **Start one or find one:** open groups are fires in a valley, by mood. Bring people through WhatsApp, Instagram, a link or the feed.
  - **Checked, so it stays safe:** groups are not end-to-end encrypted, and the app says so before you come in. Whispers for two stay end-to-end encrypted.
- **What happened next.** Add up to 5 updates to your own confession. Everyone who felt or answered it hears about it.
- **Me too.** Leave one small confession of your own under somebody else's.
- **Take back.** For 9 seconds after letting go you can take your words back, before anyone is told. They wait for you in Drafts; a recording is removed for good.
- **A helpline when words sound heavy.** One card with a number for your country, and "Go on with my words". Nothing is refused or reported because of it.
- **Confession of the night.** At 10 pm, the most felt confession of the day for people who haven't opened Confess that day.
- **One mood at a time.** The round button beside Everyone and Following shows only the mood you want to read.
- **Translate.** Read a confession written in another language in your own.
- **New avatars.** Every avatar is drawn again, with more hair, faces, builds, clothes and moving backgrounds, 36 ready-made looks and a new studio. Auras are gone: whoever still had one gets a new avatar and can change it at once.
- **Moving banners.** Drawn scenes for the top of your page, and your banner's colours in the whole app if you like.

### A new look
- **Home** is a valley at the hour it is outside, with stories as lamps on a rope. In Settings you can have them in a simple row.
- **Writing:** the paper looks like the card it becomes. Press the seal and your words go into the envelope.
- **A confession's own page:** answers without boxes around them, and the writer's own answers on the same paper as the confession.
- **Me:** your newest letters right under your picture, and what came back to you.
- **Whispers** by candlelight: a small candle shows how long words still last.
- **Notifications:** a city at night, with a lit window for everyone new. Answer and follow back right there.
- **Settings:** a room you can walk around in, with a search. Book pages and Language have their own places in it.
- **Books:** a reading room with the book you're in on the table.
- **Side menu:** a few things instead of a long list.
- **Bottom bar:** it closes while you read and comes back when you scroll up a little. You can switch that off.
- **Opening the app, joining and unlocking:** a wax seal, an evening valley, one question at a time.
- **Share with friends:** a new invite card.
- Popups and sheets match everywhere.

### Improved
- When you answer somebody's response, they now hear about it.
- Several people who felt the same confession come as one notification.
- Your details and your picture are on one page with one Save. You can add your gender if you want; it is never shown to others.
- The affiliated writers have new faces that fit what they write about.

### Behind the scenes (server)
- **SQL since 6.2, in this order, only what isn't in yet:** 0044 user_locale, 0045 post_translations, 0046 banner_v2, 0047 conmoji, 0048 user_gender, 0049 letters, 0050 voice, 0051 groups. `sql/` isn't in git, so copy the files by hand.
- **Keys:** `VOICE_KEY` (make it with `python -m app.tools.voice_key` and back it up: without it no recording can be played again) and `DM_AT_REST_KEY` for groups.
- **nginx:** pass the WebSocket upgrade for `/api/v2/groups/ws`, and `/g/`.
- **Order:** SQL, then server, then app. The old server refuses the new avatars.

### App setup
- New permission: microphone, for voice confessions.
- `app/src/main/assets/whats_new.json` has the 6.3 notes for the What's new page.
- Conmoji still says "Coming soon" in the release version, so it isn't mentioned here.

### Store listing
- **Feature graphic:** feature-graphic.png (1024×500), feature-graphic@2x.png
- **Screenshots (1080×1920):** screenshot-01-home.png, screenshot-02-voice.png, screenshot-03-letter-to-a-stranger.png, screenshot-04-groups.png, screenshot-05-faces.png, screenshot-06-whispers.png, screenshot-07-books.png, screenshot-08-map.png

### Before it goes live
- [ ] **Community guidelines** say nothing yet about voices, letters to strangers and groups. Add them in the app (`assets/terms.json`) and on the website, and raise `GuidelinesReminder.VERSION` to 4 so everyone sees them once.
- [ ] **Privacy policy (website):** voice recordings and where they are stored, letters to strangers and sealed letters on the server, group messages that Confess can check, gender.
- [ ] **Data safety in Play Console:** voice recordings, messages (groups are not end-to-end encrypted) and gender, all optional. Keep the entries from 6.0 to 6.2.
