# The Piaz for Android

Kotlin and Jetpack Compose. One Gradle project:

| Module | What it is |
|---|---|
| `app` | Phone, tablet and Chromebook app (Material 3) |
| `tv` | Android TV / Google TV app (Compose for TV, Leanback launcher) |
| `shared` | Library used by both: feeds, channel search, logos, live lineup, live wall, podcast playback, privacy WebViews |

The phone app is `news.piaz` and the TV app is `news.piaz.tv`. Separate IDs stop app stores that pick the highest version code (F-Droid, IzzyOnDroid) from offering the TV build to phones. On Google Play they are two listings.

## 3.2 (in progress)

Built from `Docs/Piaz-3.2-spec.md`, matching the iOS and tvOS apps.

- **Sections** (same names and order everywhere): News, Watch, Live TV, Shorts, Listen. Phones use a bottom bar; the top bar has the logo (opens More), search, a light/dark toggle (hold it for "Match system") and the Support heart. TVs show the sections as the top menu, plus My sources.
- **Shared config:** `shared/src/main/assets/app-config.json` is a bundled copy of https://piaz.news/app-config.json. The apps fetch the hosted copy (at most every 30 minutes) and keep the last good one. It holds the live groups, defaults, blocklist, tile limits, support links and the breaking banner.
- **Live TV:** channels play the broadcaster's official YouTube live stream in YouTube's embedded player. Raw HLS is used only for channels marked `"permission": true` in the config. Favorites (★) float to the top, pins (📌) fill the first tiles, and favorites can be reordered (drag handles on phones; hold Select, then left and right, on TV). Mainstream (compare) is its own labeled group, and Compare puts an independent channel next to a mainstream one. Tile limits come from the config: phone portrait 4, landscape 6, tablet 9, TV 9.
- **Blocklist:** Iran International, BBC Persian and Manoto never appear in suggestions, search results or defaults. Press TV is searchable only, in the F-Droid build's stream search.
- **News:** endless, 20 stories at a time from the site's public REST API, with chips (Top, Iran, Palestine, Lebanon, Yemen, Iraq, Syria, Gulf, U.S., Media), skeleton cards, pull to refresh, a "New stories ↑" pill, and a Support & Shop card every 15 stories. The last 100 stories are kept for offline reading.
- **Watch:** a Live now row of followed channels that are live, and the video most in view autoplays muted with captions (Wi-Fi only by default; never with Battery Saver or Data Saver). The setting is in More.
- **Alerts:** asked from the second visit (Breaking only, Breaking and the Daily Brief, or Off). Both builds check every 15 minutes for now. TVs show a red banner instead.
- **Support:** Become a member and Make a one-time gift open piaz.news/support in the browser. Shop appears only when the config has a shop link.

### Build flavors

| Flavor | For | Differences |
|---|---|---|
| `play` | Google Play and Amazon | No raw-stream directory. Live channels are the config's groups plus YouTube channels found by name. |
| `fdroid` | F-Droid and GitHub releases | Adds the iptv-org stream search and pasted stream addresses, labeled "Stream added by you". |

Build with `./gradlew assemblePlayRelease` or `assembleFdroidRelease`. F-Droid recipes for 3.2 and later must use `gradle: [fdroid]`.

### Not done yet (blocked)

- **Push through Firebase (Play):** needs a Firebase project and its `google-services.json`. Until then the Play build polls like the F-Droid build.
- **Breaking server function:** the website's Breaking switch and the Supabase function that writes `breaking` into app-config.json (or sends pushes) do not exist yet. The apps already read `breaking` from the config.
- **Google Play Billing outside the US:** waits on Play products (IDs are in the config under `support.iap`). All builds link to piaz.news/support for now.
- **Older videos and Live now through the YouTube Data API:** needs an API key and a server cache. Watch uses RSS (15 newest per channel) and checks each followed channel's /live page every 5 minutes in the meantime.
- **app-config.json on piaz.news:** not hosted yet; the bundled copy is used.

## License

GPL-3.0-only (see `LICENSE`), © IStudios Media LLC. The license covers the code. The Piaz name, mark and app icon are trademarks of IStudios Media LLC and are not licensed for use in forks. Playfair Display is under the SIL Open Font License.

## Build

Requirements: JDK 17 and the Android SDK (platform 35, build-tools 35). Android Studio provides both.

```bash
cd Android
echo "sdk.dir=$HOME/Library/Android/sdk" > local.properties
./gradlew assembleDebug
```

The APKs are written to `app/build/outputs/apk/debug/` and `tv/build/outputs/apk/debug/`.

Release builds: `./gradlew assembleRelease` makes minified APKs (about 3.7 MB each); `:app:bundleRelease :tv:bundleRelease` makes Play bundles. To sign them, create `keystore.properties` next to this file (it is git-ignored):

```
storeFile=piaz-release.jks
storePassword=…
keyAlias=piaz
keyPassword=…
```

Or set `PIAZ_STOREFILE`, `PIAZ_STOREPASSWORD`, `PIAZ_KEYALIAS` and `PIAZ_KEYPASSWORD`. Without a key, release APKs are built unsigned, which is what F-Droid expects. Keep the keystore and its passwords backed up somewhere safe: IzzyOnDroid and Play updates must be signed with the same key forever.

## Checked on emulators (November 26, 2026)

`screenshots/` holds captures from a Pixel 7 emulator (Android 15) and an Android TV 1080p emulator (Android 14):

- **Phone:** Today, Shorts, Watch, Listen, an article page, a YouTube video playing in the app, the 4-feed live wall, Add a source (suggestions, and a name search with no API key), and the Daily Brief playing in the background with system media controls.
- **TV:** Today, Live, the 4-feed wall (the focused feed is the one heard), Watch with YouTube playing in the app, My sources, and Add with the first suggestion focused.
- **TV add flow:** from the My sources tab, adding a suggested channel takes 3 presses (Down, Center, Center). From the Live and Watch tabs, the first card is "Add a channel".
- **Release build:** the minified phone release APK was also run (signed with a debug key for testing). Feeds, logos, video and the live wall all work.
- **Not tested:** voice search needs a device with Google speech services, so try it on real TV hardware. Real-device testing is still needed in general.

## What to edit

- **Live channels:** `app-config.json` (hosted on piaz.news, bundled copy in `shared/src/main/assets/`). Add or remove channels there, without an app update. Press TV and RT are no longer built in.
- **Built-in YouTube channels:** `Channel.builtIn` in `Models.kt`. **Suggested channels:** `Directory.kt`.
- **Tracker block list:** `Privacy` in `Web.kt`. It matches `Piaz/Views/Web.swift` on iOS.

## Privacy, as built

- No accounts, ads or analytics SDKs. OkHttp keeps no cookies.
- WebViews block Facebook, Google Analytics, Tag Manager and DoubleClick. Cookies and site storage are cleared when a view closes and at launch, which matches the non-persistent store on iOS.
- YouTube plays in YouTube's IFrame player on `youtube-nocookie.com`, inside the app, on phone and on TV.
- Memberships, accounts and the shop open in the browser. Nothing is sold in the app.
- Saved stories, channel choices and podcast positions stay on the device. Backup is turned off.
- Plain-http streams are allowed, because some broadcasters and iptv-org entries still use http.

## Open-source app stores

Store listings (titles, descriptions, icons, screenshots, TV banner, changelogs) are in `app/fastlane/` and `tv/fastlane/`. F-Droid and IzzyOnDroid both read them from the public repo.

**F-Droid** builds the app from source and signs it with its own key.
1. Publish this folder as a public repo and tag the release: `git tag v3.1 && git push --tags`.
2. The recipes in `fdroid/` already point at https://github.com/istudiosmedia/piaz-android.
3. Open a merge request adding both files to `metadata/` in https://gitlab.com/fdroid/fdroiddata (this needs a GitLab account). Or open a "Request For Packaging" issue in https://gitlab.com/fdroid/rfp with the repo link.
4. F-Droid will mark the app **NonFreeNet**, because videos come from YouTube and live streams from broadcasters. That is expected and does not block inclusion. Review usually takes a few weeks.

**GitHub releases** carry APKs signed with the IStudios Media key (kept outside the repo, in `~/piaz-signing`). Build them with `./gradlew assembleRelease` and attach them to a release named after the tag, as in https://github.com/istudiosmedia/piaz-android/releases/tag/v3.1.

**IzzyOnDroid** lists APKs from GitHub releases. **Not submitted.** IzzyOnDroid's inclusion policy (https://izzyondroid.org/docs/general/AppInclusionPolicy/) rejects apps whose code was written by generative AI tools, and this app's code was. Requests are filed at https://codeberg.org/IzzyOnDroid/repodata/issues if that changes.

F-Droid builds and GitHub release builds are signed with different keys, so a user cannot update from one to the other without reinstalling. The release notes say so.

## Amazon Fire TV

The TV app (`news.piaz.tv`) runs on Fire TV devices with Fire OS 7 or 8 (Android 9 and 11). It uses no Google services: playback is Media3 and YouTube plays in the system WebView. Fire TV has no speech recognizer for apps (its mic button goes to Alexa), so the "Say a name" button is hidden there and the on-screen keyboard is used instead.

- **Not supported:** Fire TV devices on Vega OS (the Fire TV Stick 4K Select, 2025). Vega OS does not run Android apps.
- **Sideload now:** on the Fire TV, turn on Settings > My Fire TV > Developer options > Install unknown apps for the Downloader app, then enter the GitHub release link for `ThePiaz-<version>-tv.apk`.
- **Amazon Appstore:** needs a free Amazon Developer account (developer.amazon.com). Submit the signed TV APK (the same file as the GitHub release), the 1280×720 banner, a 512×512 icon, at least three 1920×1080 screenshots, the descriptions from `tv/fastlane/`, and the privacy policy URL. Amazon tests the app on real Fire TV hardware before listing it. Amazon has no closed-testing requirement.
- **Not tested:** no Fire TV hardware or emulator was available. Check D-pad navigation, YouTube playback and the 4-feed wall on a real Fire TV Stick before submitting; older sticks have fewer video decoders and may drop wall feeds.

## Google Play launch checklist

1. **Developer account.** Register at play.google.com/console as an organization (IStudios Media LLC). This needs a D-U-N-S number, a one-time USD 25 fee, identity verification, and a public developer email and website. Organization accounts take days to verify, so start early.
2. **Closed testing requirement.** This only applies to *personal* developer accounts created after November 13, 2023. They must run a closed test with at least 12 testers who stay opted in for 14 days in a row before they can apply for production. An organization account does not have this requirement, but an internal or closed test is still worth running. For TV, also opt the TV form factor in under Release > Advanced settings > Form factors.
3. **Store listing.** Name, short and full description (adapt from `LAUNCH.md`), icon (512×512), feature graphic (1024×500), phone and tablet screenshots, a TV banner (1280×720), and TV screenshots.
4. **Data safety form.** Suggested answers, to be confirmed with counsel:
   - Data collected by the app: none sent to IStudios Media. Stories, videos and podcasts are fetched from piaz.news, Supabase, YouTube and iptv-org without identifiers.
   - Third parties: embedded YouTube players and piaz.news pages (Google Analytics is blocked in the app). Declare them as your counsel advises.
   - Data is encrypted in transit: yes, except plain-http live streams the viewer adds.
   - Users can request deletion: not applicable, because nothing is stored on a server. Clearing app data removes everything.
   - Privacy policy URL: https://piaz.news/privacy (required). Align the site's advertising wording first; see `LAUNCH.md`.
5. **Content rating.** Complete the IARC questionnaire under Policy > App content. Category: News. Expect news content showing violence and conflict, no user-generated content, and no purchases. Also answer the News app declaration: The Piaz is a news publisher, so list its ownership and contact details.
6. **Other App content declarations.** Ads: no. Target audience: 18+ (avoids Families policies). Government app: no. Financial features: none. Health: none.
7. **TV quality.** Google reviews TV apps separately. They need the Leanback launcher, a banner, no required touchscreen, full D-pad navigation and working Back. All of these are built in; check them on real hardware.
8. **Rights and sanctions.** Google may ask for proof that the app may carry each live stream (Metadata and Intellectual property policies). Live channels now play the broadcasters' official YouTube live streams, so YouTube's embedding terms cover them. Press TV is searchable only in the F-Droid build; RT is not included. Viewer-added iptv-org streams belong to their broadcasters.
9. **Release.** Upload both bundles to internal testing, then closed testing, then production with a staged rollout. Nothing has been published, and no accounts have been created.
