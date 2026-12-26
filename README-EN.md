# TiktokPatchXposed

[Русский](README.md) | **English**

An LSPosed module for TikTok. It removes ads, lets you download anything in the quality you want,
turns on features TikTok rolls out only to some people, and adds many small things: auto-scroll
everywhere, your own color, font and AMOLED theme, hiding parts of the screen, country flags,
invisible mode and auto streaks. All settings live right inside TikTok.

Current version: **4.5.0**. Tested on **TikTok 47.6.3**, **47.5.3**, **47.4.3** and **47.1.4** (Google Play and universal APK),
**Android 16**. Most features find what they need in TikTok by themselves, so
they survive TikTok updates.

> **4.6.0** is in development on `main`. We tested the settings menu and the For You filter
> on TikTok **48.2.4** with Android 16 using a preview build. No official 4.6.0 APK is available yet.

<details>
<summary><b>Screenshots from 4.5.0</b></summary>

<p align="center">
  <img src="docs/media/main-en.png" width="250" alt="The module's main settings screen">
  <img src="docs/media/status-en.png" width="250" alt="Feature status">
  <img src="docs/media/interface-en.png" width="250" alt="The Interface section">
</p>
<p align="center">
  <img src="docs/media/hide-en.png" width="250" alt="Hide elements">
  <img src="docs/media/color-en.png" width="250" alt="Own accent color">
  <img src="docs/media/downloads-en.png" width="250" alt="Downloads and links">
</p>
</details>

## Installation

**You need:** Android 8.1 or newer, root and [LSPosed](https://github.com/JingMatrix/LSPosed)
(libxposed 101–102 or the old LSPosed 1.9.x), TikTok from Google Play (`com.zhiliaoapp.musically`).

1. Download the APK from the latest [release](https://github.com/hik0w/TiktokPatchXposed/releases/latest) and install it.
2. Enable the module in LSPosed and tick TikTok.
3. Force-stop TikTok and open it again.

### Where to find settings

- **4.5.0** — Profile → ☰ → Settings and privacy → TiktokPatchXposed.
- **4.6.0 in development** — Profile → ☰ → Mod settings.

Settings follow TikTok’s language and are available in 13 languages. A Restart button appears
when needed. Before moving from 4.5.0, export a JSON backup under More. The new version uses
a different signing certificate. Enable only one version of the module for TikTok in LSPosed.

Features marked 🧪 have limited testing.

<details>
<summary><b>Features on main, including changes for 4.6.0</b></summary>

### Feed
- **For You → Language filter**. Pick one or more **Video languages**, or choose **Same as TikTok**
  to follow the app language. This filter applies only to For You.
- The module checks the languages of original captions, on-screen text and photo post titles.
  A match with any selected language is enough. If those signals are missing, it checks the
  description. Posts with no known language stay in the feed. The SIM country has no effect.
  Countries you block manually in your own filter still apply separately.
- **Hide photo posts** keeps one post if a batch contains only photos.
- **No ads**: in the feed, at startup, inside videos and in other video lists.
- **Hide LIVE**: streams in the feed and the LIVE button.
- **Hide "People you may know"**: videos and whole cards with people from your contacts.
- **Hide paid content and products**, **hide AI videos**.
- **Only fresh videos**: hides recommendations older than the chosen period.
- **Hide videos I've seen**: the module remembers what you watched and leaves it out when TikTok sends it again.
- **Own filter**: by words, hashtags, authors, countries, minimum likes and views.

### Playback
- **About this video** — hold the date in the feed to see video details and counts. Tap a row to copy its value.
- **Speed while holding** — choose a speed from 1.25× to 3× when you hold the edge of a video. The default is 2×.
- **Auto-scroll everywhere**: in search, following and chats; profiles and liked videos have their own switch in the
  long-press menu. Off everywhere by default; photo posts by music length.
- **Exact date and time**: on videos, stories, comments and reposts, with seconds if you like.
- **Exact numbers**: likes, comments, shares, views and profile counts in full.
- 🧪 **Double tap** — choose Like, Comments or Do nothing. If you previously disabled likes on
  double tap, your setting carries over as Do nothing. In Comments mode the module skips the tap
  when the comments button is unavailable. The heart button still works.
- 🧪 **Picture-in-picture**: TikTok's own floating video window.
- **3× speed** has its own switch next to the list of playback speeds.
- **Screen refresh rate**: hold 60, 90 or 120 Hz; TikTok no longer lowers it to the video's frame rate.
- **Own speeds** and **remember speed**.
- **Resume where you left off**, **keep "Clear display"**.
- **Seek on every video**: on short ones the bar stays hidden, drag along the bottom edge of the video.
- 🧪 **Sound in muted videos**: brings back sound TikTok turned off over copyright, if the video still has it.
- **Quality for Wi-Fi and mobile data separately** (best, saver or TikTok's choice), 🧪 **H.264 video**,
  **no HDR**, 🧪 **photos in the best quality** (up to 8 MP).

### Interface
- **Navigation** — dim TikTok’s top and bottom bars independently. Two more switches hide
  the Friends tab and the + button. Android’s system bars stay unchanged.
- **Own accent color**: a palette or HEX; recolors TikTok's red in buttons, icons, likes and your name.
- **Own font**: the system font or any `.ttf` / `.otf` from your phone instead of TikTok Sans.
- **AMOLED theme**: pure black, turns TikTok's dark theme on by itself.
- **Hide elements**: side buttons, the music disc, author and caption, the Tako button.
- **Interface opacity**, **OLED burn-in protection** and **keep brightness** (TikTok no longer turns it up in the camera and editor).
- **New profile layout**, 🧪 **account creation date** under the name, **hide stories in the Inbox**.
- **Time on messages**: under every chat message.
- **"Read all"**: hold the Inbox tab.
- 🧪 **Keep unsent messages**: a message the other person unsent stays, marked "Unsent" in red; photos, videos and stickers are still in beta.

### Comments
- **TikTok's translate buttons**: an icon on every foreign comment and "Translate all" in the
  comments header, even if TikTok never showed them to you.
- **Auto-translate comments**: turns TikTok's translation on for all comments right away.
- **Copy text only**, **author's country** (a flag next to the video date, in profiles and in comments), **@username of commenters**.
- **Flag details**: tap the flag to see the account and video region, languages and tagged place.
- 🧪 **Up to 9 photos in a comment**.

### Manage account
- **Repost with a comment** and 🧪 **repost your own videos**.
- 🧪 **Block repost on hold** prevents the repost menu from opening when you hold the heart.
  You can still repost from Share. Suggestions after an ordinary like may still appear.
- **Remove all reposts** shows a count first. Deletion requires separate confirmation and cannot be undone.

### Downloads and links
- **No watermark**, **download any video**, **quality picker** and "Audio only".
- **Photo posts** — save every photo or select individual ones. Files keep their original order and numbering.
- 🧪 **Comments and replies** (Android 10+). Enable “Choose quality” for videos or “Save photos from a carousel”
  for photo posts. Tap Share → Download → Comments and replies. The export appears in shared Downloads at
  `Download/comments_<video_id>/comments.json`. Android keeps a separate copy for repeated exports.
  - **JSON only** saves text, authors, dates, likes, reply links and attachment flags in the
    `tiktok-comment-downloader` format.
  - **With attachments** also saves photos and stickers in `images/`, voice comments in `audio/` and
    Live Photo clips in `videos/`. The `images`, `audio_file` and `videos` fields contain relative paths to
    saved files. Separate videos linked from comments are excluded.
  - Tap the progress bar above the bottom tabs for counts, speed and elapsed time. The percentage appears
    when the post and comment list report the same total. “Minimize” keeps the export running.
    Progress also appears in the notification shade if TikTok notifications are enabled.
  - Choose “Stop and save” in the panel or the same post’s download menu to keep the items received so far.
    Stopping before the first item creates no file. Incomplete exports include `partial_reason`
    and, when applicable, the number of `missing_attachments`.
- **Stickers and photos from comments**, **stickers from chats**.
- **Text and links in comments** — press and hold a comment to select text or open a link.
- **Save stories and highlights** (hold a story) and **profile photos** (hold the enlarged photo).
- 🧪 **Record LIVEs**: a REC button in a LIVE records it in the quality you pick to Movies/TikTok (MP4), or copies the stream link. Android 10+.
- **Save location and names**: where files go (by type, Download or DCIM) and a name template with author, date and quality.
- 🧪 **Upload in HD**, as with TikTok's "Upload HD" switched on, and a 🧪 bitrate choice: 12, 20 or 30 Mbit/s.
- 🧪 **Upload the original (up to 4K)**: an unedited video goes up as the file itself, without TikTok re-encoding it.
- **Clean links** (no tracking), **links in your browser**, **screenshots everywhere**.

### Privacy
- 🧪 **Invisible mode**: not showing up in story and highlight views (a separate 🧪 switch), profile and video views. On your phone the story still counts as watched.
- **In chats:** hide "typing…", 🧪 "online" and 🧪 "Read" (with "Mark as read" in a message's menu
  and "Read" when you reply).
- 🧪 **Block location**, 🧪 **hide VPN**, 🧪 **random device ID**, 🧪 **hide root**,
  🧪 **no motion tracking**, **no passkey prompts**.
- **Analytics:** block third-party trackers (Google/Firebase, Facebook, AppsFlyer) and 🧪 don't send TikTok's analytics.

### Region
- **Country**: SIM, carrier and time zone of about 190 countries (Germany by default).
- **Preferred languages** — when region spoofing is on, ask TikTok for videos in the languages
  selected under Feed. If the language filter is off, the request uses the app language.
  The filter itself also works with region spoofing off.
- 🧪 **Own recommendation region**: the SIM stays in the chosen country while the feed comes from another one.

The module doesn't change the account's region or your IP address, so the result isn't guaranteed.

### Streaks
- **Auto streaks**: keep existing streaks in one-to-one chats going while TikTok is open. Sent
  when a streak starts to fade, or at your own time (if it would end sooner, it goes an hour before
  the end). A flame or a sticker from your favorites, to everyone or only chosen chats; the settings
  show how it will look in the chat. If you already wrote to that chat today (also from another
  phone), nothing is sent again. If TikTok rejects a flame, you get a notification.

### Experiments
The former switch for extra features is now split into eight settings in their respective sections.
They cover press-and-hold gestures, favorites, media comments, comment sorting and reactions, chat
archive, background playback, TikTok auto scroll and the date in the feed. Upgrades and imports
from older backups carry over the previous choice and preserve explicit values for the new settings.

- 🧪 **No forced login**, 🧪 **no hashtag limit**, 🧪 **camera extras** (teleprompter, green screen).

### Settings screen
Search for a setting by name. Tap a switch or drag it sideways. In the A/B flag editor,
you can search, mark favorites and view changed flags. Open a row to see its key and values.

Under More you can export settings as JSON, review changes before importing and reset settings.
You can undo the last import until you leave settings. Edits made after the import are preserved.
Feature status shows which features are available in your TikTok version. If TikTok closes
immediately after startup three times in a row, the module enters **safe mode** for the next launch.
Check the contents of any bug report before sharing it.
</details>

<details>
<summary><b>Troubleshooting</b></summary>

- **The module isn't in TikTok's settings**: check that the module is enabled in LSPosed with TikTok
  ticked, then force-stop TikTok.
- **A feature stopped working after a TikTok update**: open "Feature status". If it says "Not found
  in this TikTok version", open an [issue](https://github.com/hik0w/TiktokPatchXposed/issues) with your TikTok version.
- **TikTok shows "Restore the app"**: tap **Cancel**; restoring resets TikTok's data.
- **Limits:** the TikTok icon can't be changed; some elements drawn as pictures may keep TikTok's colors.
</details>

<details>
<summary><b>Compatibility and building</b></summary>

The module relies only on TikTok's readable names and finds obfuscated places by itself on the
first launch of a new version (by strings and signatures), then remembers them. Compressed code
(betas, universal APKs), moved classes and TikTok patched with LSPatch are supported. Each feature
starts separately: if one isn't found, the others keep working.

Building needs Java 17 and Android SDK 36.

```shell
cd source
./gradlew testDebugUnitTest testReleaseUnitTest lintRelease assembleRelease
```

To test the settings screens on Android API 27, 35 and 36, switch to JDK 21 and run the following
command from `source`. Robolectric uses synthetic data and runs without a phone.

```shell
./gradlew -PsettingsUiTests=true :app:testReleaseUnitTest --tests "*UiTest"
```

The build produces `source/app/build/outputs/apk/release/app-release-unsigned.apk`.
Sign this APK before installing it.
</details>

## Disclaimer

Modifying the client and automated actions can lead to account restrictions. Use at your own risk.
This is an unofficial project, not affiliated with TikTok or ByteDance.

**MIT** license, see [LICENSE](LICENSE).
