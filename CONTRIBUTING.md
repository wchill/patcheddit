# 👋 Contribution guidelines

This document describes how to contribute to Morphe Patches template.

## 📖 Resources to help you get started

* [Issues](https://github.com/wchill/patcheddit/issues) are where we keep track of bugs and feature requests

## 🙏 Submitting a feature request

Features can be requested by opening an issue using the
[Feature request issue template](https://github.com/wchill/patcheddit/issues/new?labels=Feature+request&template=feature_request.yml&title=feat%3A+).

## 🐞 Submitting a bug report

If you encounter a bug while using Patcheddit, open an issue using the
[Bug report issue template](https://github.com/wchill/patcheddit/issues/new?labels=Bug+report&template=bug_report.yml&title=bug%3A+).

## 📝 How to contribute

1. Before contributing, it is recommended to open an issue to discuss your change
with the maintainers of Patcheddit.
2. Development happens on the `dev` branch. Fork the repository and create your branch from `dev`
3. Commit your changes
4. Submit a pull request to the `dev` branch of the repository and reference issues
that your pull request closes in the description of your pull request
5. Our team will review your pull request and provide feedback. Once your pull request is approved,
it will be merged into the `dev` branch and will be included in the next release of Patcheddit.

## Writing patches

Use Morphe's unified `patch {}` DSL for both resource and bytecode changes.
In `execute` and `finalize`, call patcher functions such as `document()`,
`resourceFile()`, and `mutableClassDefBy()` directly rather than passing a
patch context to helpers.

Use `RedditRouteResponseShim` for Reddit API interceptors that match the outgoing request.
Use a predicate for dynamic routes; filters that inspect the final response URL after redirects
should keep that check on the response.

Reddit HTTP requests to `reddit.com` and its subdomains share a per-process Guava `RateLimiter`
for 20 starts per second and a semaphore for 20 active exchanges. Apply both at the exchange
boundary, after cache lookups, and release the slot when the response body finishes or closes.

The shared `/api/morechildren` fallback returns each branch parent-first. If an upstream
error defers children, use Reddit's `more` rows to place the continuations. The request
identifies the post and child IDs, but not their parents.

To pass extra data to a native post or comment model, write a `patchedditMetadata` object
inside the Thing's `data`. Patches can read and modify it using
`ThingMetadataCarrier.getPatchedditMetadata()`; the map is mutable and never null.
Use patch-specific keys and JSON-compatible values. Native cache and Parcel bindings carry
the map with the Thing; there is no separate metadata store. Do not put credentials or
account identifiers in cached metadata.

`patchedditMetadata.feedFilter` contains the inputs for feed rules, even when the rules
are off. The network hooks only attach metadata; `ModelFeedFilter` evaluates the
snapshot at the native feed and comment hooks. Blocked-author rules use Reddit's
`author_is_blocked` flag in that snapshot, not a separate block-list request. Each new
response replaces the snapshot, including when the flag is false or absent. Hidden
scores are not copied.

Sync applies Patcheddit post rules in its stock listing parser, before accepted posts
are cached. Refresh the listing after changing rules to fetch posts omitted by the old
rules. In hide mode, comment rules prune branches at cursor handoff. In collapse mode,
the listing keeps its native rows and uses Sync's stock collapsed-children mechanism,
not the separate `comment_filtered` flag. The other clients likewise run collapse
matching at their native comment initialization paths, not in view binding.

## Vendoring extension dependencies

Shade bundled third-party code under `app.morphe.extension.vendored` and shrink only the vendored input in that pass.
The shared extension runs isolated R8 passes for Guava and Jackson. Keep their entry points in
`proguard-vendored-guava.pro` and `proguard-vendored-jackson.pro`; the normal extension keep rules stay unchanged.
Use the original artifact configurations `vendoredGuava` and `vendoredJackson` for offline license notices.
JVM-side patch code and tools use the unshaded Jackson dependency. Do not add a second JSON library to the Android payload.

The archive HTTP helpers, Arctic Shift and Wayback clients, throttles, and Arctic Shift preference
live in `:extensions:shared:library`. Clients pass their own Markdown renderer when merging Arctic
Shift content into a Reddit response. Boost depends on the compiled shared library rather than
adding its source directories to Boost. It retains its native OkHttp and Reddit bindings.

The Room-backed archive cache is part of `:extensions:shared:library`. Extension preparation relocates
Room, SQLite, and coroutines under `app.morphe.extension.vendored` to avoid host-library conflicts.
Keep the existing `undelete_cache.db` name and schema compatible when changing cache code.

## Updating Boost's library mapping

`scripts/update_boost_mapping.py` transfers the previous vetted `mapping.txt`
to a new stock Boost APK. It requires Python, the repository's Gradle/JDK setup
and dependencies, and Android SDK Build Tools (`aapt2`). Set `ANDROID_HOME` or
supply `--aapt2`; Gradle still needs its normal Android SDK configuration.
APKs are only parsed, never installed or executed.

```sh
python3 scripts/update_boost_mapping.py \
  --old-apk /path/to/boost-old.apk \
  --old-mapping /path/to/mapping-old.txt \
  --new-apk /path/to/boost-new.apk \
  --report build/boost-mapping-review.json \
  --output-mapping build/boost-mapping-proposed.txt
```

The script caches DEX inventories by APK checksum, extraction schema, and
extractor/dependency version under `build/boost-fingerprints`. Override this with
`--cache-dir`. It uses normalized instructions, registers, resources, control
flow and exception handlers, then propagates matching call/field references.
Preserved original API names and constant values provide additional anchors.
`--no-source-metadata` disables source-file-name hints.

The JSON report lists matches and their evidence, unresolved symbols with
review-only similarity candidates, conflicting correspondences, and matched
methods whose normalized bodies changed. Inlining, merging, missing
declarations, and ambiguous getters require review; similarity candidates are
never promoted automatically, and their scores are not confidence probabilities.
A match identifies a symbol, not unchanged
behavior. APK resources, reflection, native code, and patch behavior still need
their usual audits.

When using Boost's existing resources in injected bytecode, look up their IDs
by type and name with `resourceId` rather than copying numeric IDs from an APK.

Exit status `0` means the mapping is complete with no body differences; `2`
means review is required; `1` means an input/extraction error or a mismatch
against an optional benchmark. An incomplete/conflicting mapping is not
emitted, and existing output files are left untouched. A complete proposed
mapping may still require review of body differences before release.

Use `--expected-mapping /path/to/reviewed-new-map.txt` to measure recovery
against a known release. That file is read only after matching and never used
to choose targets. This does not update `bindings.json`, patch compatibility,
or generated release metadata.

Run the focused tests with:

```sh
python3 -B -m unittest discover -s test -p test_update_boost_mapping.py
```

Set `BOOST_MAPPING_OLD_APK`, `BOOST_MAPPING_OLD_MAP`, `BOOST_APK`, and
`BOOST_MAPPING_EXPECTED` to the old APK/map and new APK/reviewed map for the
releases you want to compare. The recovery test checks every recovered target
against the supplied new mapping and derives counts and recovery rates from
those mappings.
Both complete and review-required results are supported.
Its report is saved to `build/boost-mapping-tests/recovery.json`.

## Listing and refresh-rate device tests

On a disposable APK signed with the fixture key, run `RAllDeviceTest` with
**Reddit API fixes** applied. Pass `--arg stock=baconreader` for BaconReader to
exercise its Apache request path as well as OkHttp. The fixture preserves the
query and headers and checks that unrelated routes are left alone without using
the live Reddit service.

Run `AdaptiveRefreshRateDeviceTest` with **Prefer high refresh rate** applied.
It checks the settings switch and the Android window and view hints with the
switch on, off, and back on. For Boost, pass
`--arg preference=morphe_boost_prefer_high_refresh_rate`.

## Share links and native media device tests

Run `ShareLinksDeviceTest` against a disposable, package-renamed APK with
**Reddit API fixes** applied and the same signing key as the fixture. The suite
requires an `app.patcheddit.rollout.*` package because it replaces HTTPS
transport in that process. It covers shared post/comment routing, user links,
redirect chains, tracking removal, comment context, and failure fallback.
It seeds fake tokens in each client's native session and checks that direct
and wrapped `/s/` links resolve when anonymous requests are blocked, without
sending the bearer to the public web host or to link wrappers.
Boost also exercises direct Android app links through its external activity.
Infinity checks that share links use the native guest OAuth session when signed out.
Joey adds permalink cases; RIF checks its external image link
filters and exercises image routing through the in-app router and WebView,
including the Matrix redirect cache.

```sh
python3 -B test/run_device_tests.py \
  --sdk "$ANDROID_HOME" --serial "$ANDROID_SERIAL" \
  --package "$DISPOSABLE_PACKAGE" --keystore "$FIXTURE_KEYSTORE" \
  --suite app.patcheddit.fixture.ShareLinksDeviceTest \
  --source test/device/ShareLinksDeviceTest.java --arg stock=joey
```

Use `stock=baconreader`, `boost`, `joey`, `relay` (including Pro), `rif`,
`platinum`, `syncforreddit`, or `infinity` as appropriate. The resolver uses synthetic
responses, not a Reddit account. The RIF fixture checks external intent matching
without launching MainActivity because a package-renamed build still refers to
stock content providers at startup.

On a disposable Boost APK with **Reddit API fixes**, run `BoostHistoryDeviceTest`
with `--suite app.patcheddit.fixture.BoostHistoryDeviceTest` and
`--source test/device/BoostHistoryDeviceTest.java` (no `stock` argument).
It checks native History pagination and that other requests still complete
while a History page is waiting for a response.

On a disposable Infinity APK with **Reddit API fixes**, run
`--suite app.patcheddit.fixture.InfinityApiLookupsDeviceTest` with
`--source test/device/InfinityApiLookupsDeviceTest.java --source test/device/ArchivedCommentThread.java`.
Use `--arg stock=plus` or `--arg stock=patreon` for 8.4.0, `--arg stock=plus-835`
for Plus 8.3.5, or `--arg stock=legacy-plus` for Plus 8.1.4. The fixture exercises
the native HTTP path with scripted Reddit replies.

On Infinity+ 8.4.0, add `--arg synthetic=true` to verify native depth-29 comment
models, an expansion of 25 replies, and continuations under separate parents
without downloading archive assets.
`InfinityNetworkThrottleDeviceTest` checks 35 real native HTTP exchanges through
a loopback proxy and verifies that completed responses release every permit.
Run it on a disposable Infinity+ 8.4.0 APK with cleartext traffic enabled in the
fixture manifest; no Reddit account or external connection is used.

To replay thread `1ya8t7g`, fetch the archive snapshots and pass both as assets:

```sh
curl -fsS 'https://arctic-shift.photon-reddit.com/api/comments/tree?link_id=1ya8t7g&limit=5000' -o thread.json
curl -fsS 'https://arctic-shift.photon-reddit.com/api/comments/tree?link_id=1ya8t7g&limit=500' -o thread-limited.json
```

For Infinity, add `--asset thread.json --asset thread-limited.json --arg archive=true`
to check depth-29 ordering, a batch of over 20 replies, and separate continuation parents.
For Boost, use the same assets with `--suite app.patcheddit.fixture.BoostMoreCommentsDeviceTest`
and `--source test/device/BoostMoreCommentsDeviceTest.java --source test/device/ArchivedCommentThread.java`.
The fixture can run on the original package without changing app data. It loads the native
comments fragment, completes two expansions whose positions have shifted, and verifies that a
result from before a refresh does not modify the new list.

`BaconReaderSyncCommentVideoDeviceTest` exercises the native player handoff
with **Fix comment video links** applied. Pass `--arg stock=baconreader` for a
package-renamed BaconReader fixture.

On a disposable Sync APK with **Reddit API fixes**, run `SyncUserInfoCacheDeviceTest`
using `--suite app.patcheddit.fixture.SyncUserInfoCacheDeviceTest` and
`--source test/device/SyncUserInfoCacheDeviceTest.java`. It overlaps Sync's
account and Gold requests in Volley's native coalescer with scripted replies.
Use `--arg expect-collision=true` on an affected build to reproduce the crash
without making live Reddit requests.

`SyncFeedFilterDeviceTest` exercises the stock listing parser on Sync Free and
Pro, including native keyword rules, cache metadata, the thread-header and
non-listing bypasses, and native comment collapse and hide behavior.

On an APK with **Universal content filtering**, run
`--suite app.patcheddit.fixture.FeedFilterRuleEditorDeviceTest` with
`--source test/device/FeedFilterRuleEditorDeviceTest.java`. It exercises the
the comment-count toggle, the comment filtering mode selector, global and
per-subreddit rule lists, and cancellation and confirmation of deletion. `BoostCommentCollapseDeviceTest`
also checks that Boost can reopen filtered branches and collapses matching
branches inserted by **Load more**. Both fixtures restore their preferences.

With **Fix Redgifs API** applied to Joey or BaconReader, the Redgifs fixture
checks native playback with a synthetic H.264/AAC clip and scripted metadata.
Run it on a disposable install signed with the matching fixture key:

```sh
ffmpeg -i test/device/media/inline-video.mp4 -stream_loop -1 \
  -i test/device/media/inline-audio.m4a -map 0:v:0 -map 1:a:0 \
  -c copy -shortest -movflags +faststart /tmp/redgifs-clip.mp4
python3 -B test/run_device_tests.py \
  --sdk "$ANDROID_HOME" --serial "$ANDROID_SERIAL" \
  --package "$DISPOSABLE_PACKAGE" --keystore "$FIXTURE_KEYSTORE" \
  --suite app.patcheddit.fixture.RedgifsPlaybackDeviceTest \
  --source test/device/RedgifsPlaybackDeviceTest.java \
  --asset /tmp/redgifs-clip.mp4 --asset test/device/media/inline-video.mp4 \
  --arg stock=joey
```

Use `stock=baconreader` for BaconReader. The fixture does not contact Redgifs.

With **Fix random subreddit** applied, use `RandomSubredditDeviceTest` on a
disposable, package-renamed APK. The fixture checks the compiled provider
preference and both request paths without a Reddit account:

```sh
python3 -B test/run_device_tests.py \
  --sdk "$ANDROID_HOME" --serial "$ANDROID_SERIAL" \
  --package "$DISPOSABLE_PACKAGE" --keystore "$FIXTURE_KEYSTORE" \
  --suite app.patcheddit.fixture.RandomSubredditDeviceTest \
  --source test/device/RandomSubredditDeviceTest.java --arg stock=joey
```

Use the appropriate `stock` value: `boost`, `infinity` (Infinity+ 8.4.0),
`joey`, `relay`, `rif`, `platinum`, or `sync`. With **Log exceptions** applied,
add `--arg verifyExceptionLog=true` to check that a failed lookup is reported
without sending any request to the retired Random feed.

With **Reddit API fixes** applied to Relay, run `RelayMediaLinksDeviceTest`
with `--arg stock=gallery` for Free or `--arg stock=gallery-pro` for Pro and
the media assets under `test/device/media/`. This checks gallery repair and
native GIF decoding without requiring **Fix Reddit media link handling**.
With **Inline media** applied, include `--source test/device/RelayInlineMediaDeviceTest.java`
and pass `--arg inline=true` (without `stock=gallery` or `stock=gallery-pro`)
to check preview sizing, comment taps, and scroll anchoring.

With **Universal content filtering** applied to Relay Free or Pro, run
`--suite app.patcheddit.fixture.RelayMoreCommentsDeviceTest` with
`--source test/device/RelayMoreCommentsDeviceTest.java`. It exercises the native load-more
result constructor and checks that matching branches still collapse.

## Joey ad-banner device test

On a disposable, package-renamed Joey 2.1.6.5 APK with **Disable ads** applied,
run `JoeyAdsDeviceTest` with `--suite app.patcheddit.fixture.JoeyAdsDeviceTest`
and `--source test/device/JoeyAdsDeviceTest.java`. The fixture simulates the
billing result after the grace period expires without changing the device clock.
The APK-backed feed-fingerprint regression runs with
`JOEY_APK=/path/to/Joey.apk ./gradlew :patches:test --tests '*JoeyFeedFilterTest'`.

## Settings theme device tests

On Android 7.1 (API 25), shared settings use a framework light or dark palette
when the client doesn't provide a legacy-compatible overlay. This keeps
unresolved host theme attributes out of framework preference layouts. To test
rif's legacy overlay, install patched RIF Free and Platinum
APKs with **Universal content filtering** and their matching test keys, then run:

```sh
python3 -B test/run_device_tests.py \
  --sdk "$ANDROID_HOME" --serial "$ANDROID_SERIAL" \
  --package com.andrewshu.android.reddit \
  --package com.andrewshu.android.redditdonation \
  --suite app.patcheddit.fixture.RifSettingsThemeDeviceTest \
  --source test/device/RifSettingsThemeDeviceTest.java
```

The RIF fixture opens Patcheddit settings, Feed, Content filtering, Media,
Diagnostics, and both log screens in light and dark without changing the saved
theme. On Android 16 with system Dark theme off, run
`InfinitySettingsThemeDeviceTest` on Infinity Plus and Patreon to verify their
forced Dark and AMOLED palettes in Patcheddit. The fixture restores the theme
preferences after testing.

On Android 7, run `BoostFullBackupDeviceTest` with `--arg phase=legacy` to check
that patched Boost starts and shows only its native settings-only backup actions.
The full backup/restore fixture still requires Android 8 or newer.

## Inline-media layout device test

On disposable Boost, Relay Free/Pro, and rif Free/Platinum installs with inline
media included, run `InlineMediaLayoutDeviceTest` with
`--source test/device/InlineMediaLayoutDeviceTest.java`. It checks the slider's
percentage label and persistence, every width and alignment against painted
previews in LTR and RTL layouts, and the rif width preference migration.

## RIF inline-media device tests

Install the patched free and Platinum APKs, signed with the matching test keys.
Open each app once and dismiss any startup dialogs before running the fixture.
The fixture exercises native body layouts, synthetic images/albums/video, gestures,
cache expiry, failure recovery, and player teardown. It restores changed preferences.

```sh
python3 -B test/run_device_tests.py \
  --sdk "$ANDROID_HOME" --serial "$ANDROID_SERIAL" \
  --package com.andrewshu.android.reddit \
  --package com.andrewshu.android.redditdonation \
  --suite app.patcheddit.fixture.RifInlineMediaDeviceTest \
  --source test/device/RifInlineMediaDeviceTest.java \
  --asset test/device/media/inline-video.mp4 \
  --asset test/device/media/inline-audio.m4a \
  --asset test/device/media/inline-animation.gif
```

By default, matching PKCS12 test keys are read from
`test/.cache/device-signers/PACKAGE.p12`; use `--keystore` to override.
These fixtures do not establish live-host availability or older Android decoder behavior.

The signed-out feed regression uses the same runner and APKs with
`--suite app.patcheddit.fixture.RifGuestListingsDeviceTest` and
`--source test/device/RifGuestListingsDeviceTest.java`; no media assets are
needed. It uses synthetic responses unless you pass `--arg live=true`.

## Non-destructive Boost data-helper tests

`BoostSafeDataDeviceTest` can run inside the normal Boost package with its matching
signing key. It never replaces the selected account or native HTTP session. To
read the existing permanent NSFW lock without changing it:

```sh
python3 -B test/run_device_tests.py \
  --sdk "$ANDROID_HOME" --serial "$ANDROID_SERIAL" \
  --package com.rubenmayayo.reddit \
  --suite app.patcheddit.fixture.BoostSafeDataDeviceTest \
  --source test/device/BoostSafeDataDeviceTest.java --arg phase=read-state
```

Omit `--arg phase=read-state` to exercise the production backup, lock, OAuth
validator, and exception-report helpers:

* Actual saved-data export is streamed to an in-process ZIP/CRC validator and
  discarded inside Boost. No credential archive is saved or copied off-device.
  Export/rejection/staging/restore round-trips additionally use a context wrapper
  with fixture-only database/data paths and separately named preferences. They
  never stage a restore in the real app's backup directory.
* Permanent-lock activation and lock-preserving restore affect only those
  isolated preferences. For an unlocked real installation, the real confirmation
  is shown with its activation button disabled, then cancelled. The existing real
  lock is never activated or removed.
* OAuth requests stop at an interceptor attached to a new client and use synthetic
  credentials. Actual selected-account export is parsed/validated privately without
  displaying credentials, client IDs, or account names. The fixture never calls
  account save/activate or opens the real token-export screen.
* Report append, redaction, deletion, stale-preview protection, and clear operate
  on a newly constructed report store in the fixture directory, not the global
  diagnostics store.

The fixture checks the live preferences and account row count for changes and
removes its own files/preferences in `finally`. `--arg display=true` shows a
nonsecret summary in a native settings host for recording; this is explicitly a
backend-fixture summary, not a demonstration of replacing a live account.

These alternatives do **not** make the destructive `BoostFullBackupDeviceTest`,
`MatureContentLockDeviceTest`, or `MorpheReportDeletionDeviceTest` safe on a user's
installation. Keep their disposable-install restrictions. Likewise, do not bypass
the renamed-package guards or token seeding in the History/share/random suites.

The normal-package alternatives also include:

* `BoostSafeApiDeviceTest`: owned JRAW client, bounded History fallback and native
  scheduling, unavailable/redirected History entries, isolated share redirects;
  `--arg phase=public-read` instead makes a
  read-only public listing request using the preserved native session, without
  exporting response bodies or authentication headers.
* `BoostArchiveDeviceTest`: production Imgur/Reddit recovery on owned upstream
  replies, with rollback-scoped archive-only timeout clients. Pass
  `--arg case=06-imgur-restore` or `--arg case=07-reddit-undelete`.
* `BoostSpoofDefaultsDeviceTest`: a separate native preference-wrapper instance
  checks compiled defaults and explicit override precedence, not the live singleton.
* `BoostImgBbTransportDeviceTest`: the production multipart uploader receives a
  generated image and synthetic key. Only that exact fake-key endpoint is
  intercepted; unrelated framework URLs retain their original HTTPS handler.
  Its factory/cache state is restored, and no live upload or real API key is used.

Run media/native-host fixtures separately and force-stop Boost between suites so
process-local Glide registrations and fixture callbacks cannot leak into normal
use. Recording mode is for the coordinated capture harness; native navigation
recordings additionally require its public-screen ready/ack handshake.

`BoostImageSearchDeviceTest` targets the four patched engines in Boost 1.14.5:
Google Lens, Bing, Yandex, and TinEye. It captures outgoing intents without opening
those services, checks the complete encoded source URL, and restores preferences.

## Boost inline-media device tests

With the patched Boost 1.14.5 APK installed and its matching test key available:

```sh
python3 -B test/run_device_tests.py \
  --sdk "$ANDROID_HOME" --serial "$ANDROID_SERIAL" \
  --package com.rubenmayayo.reddit \
  --suite app.patcheddit.fixture.BoostInlineMediaDeviceTest \
  --source test/device/BoostInlineMediaDeviceTest.java \
  --asset test/device/media/inline-animation.gif
adb -s "$ANDROID_SERIAL" shell am force-stop com.rubenmayayo.reddit
```

The fixture uses native Glide with synthetic responses. It checks taps inside and
outside portrait previews, verifies a visible preview survives window focus loss,
and restores its test preferences, including after an interrupted run. Force-stop
clears the temporary transport before normal use.
Use `--arg touch-only=true` to run just the touch regression without a focused window.

To check the committed-swipe redraw, open a post with a loaded inline preview
from Boost's History and swipe back from inside the post, away from Android's
gesture edge. Record several exits: the post should never reappear after
History is shown. A short, cancelled swipe should leave the post visible.

### Controlled native Boost UI and keyboard fixtures

The `BoostNativeUiSupport` fixtures use the existing normal package and matching
signer, not a renamed app or a replacement account. They snapshot/restore typed
preferences and isolate native History preference references. Scoped HTTP routes
serve only owned test content; the real JRAW session is retained, and unrelated
server writes are suppressed. Force-stop between suites to discard process-local
Glide test transports. Do not clear data or uninstall Boost.

`BoostHistorySwipeDeviceTest` physically opens a controlled native History row,
scrolls a native wide table, and repeats cancelled/committed post swipes with decoded
inline images/GIFs. Include `BoostNativeUiSupport.java`,
`BoostInlineMediaDeviceTest.java`, and `inline-animation.gif` with the suite.
`BoostGalleryLifecycleDeviceTest` uses actual declared GalleryCommentsActivity
pages and local media on `127.0.0.1:18765`; background/foreground transitions,
rapid physical paging, corrupt-media recovery, and final player release are checked.

Other native fixtures cover attached depth indicators (`BoostAttachedDepthDeviceTest`),
native archive badges and Reload/Refresh (`BoostArchiveUiDeviceTest`), real native
code/feed binders (`BoostNativeFormattingDeviceTest`), drawer/footer scrolling
(`BoostDrawerInteractionDeviceTest`), native comment-tree interactions
(`BoostCommentTreeUiDeviceTest`), TrendingTodayFragment (`BoostTrendingUiDeviceTest`),
and RichFlairView (`BoostNativeFlairDeviceTest`). Model-rendering fixtures also need
`BoostNativeModelViews.java`, `BoostHistorySwipeDeviceTest.java`, and
`BoostInlineMediaDeviceTest.java` as sources.

Pass `--synthetic-ime` for `BoostSearchInteractionDeviceTest` or
`BoostKeyboardEditorUiDeviceTest`. The runner installs a dictionary-free auxiliary
IME and fixture-only grantable GIF provider, never replaces Boost, and restores
the default/enabled IMEs, subtype and subtype history before removing that auxiliary
package. Include `inline-animation.gif` for the GIF permission/read checks.
`test/output/device-tests/fixture-ime-state.json` is a serial-bound recovery receipt;
the next IME-enabled run restores a pending receipt before proceeding. Never delete
it to bypass recovery. The GIF provider serves only its bundled fixture asset,
not user files. Recordings must be reviewed and retain the actual installed APK
hash at capture time; component-result text is not visual UI proof.

`BoostInboxProfileUiDeviceTest` exercises the real native Inbox/Profile hosts
without reading a live inbox: owned replies intercept message/user routes and
the normal-package support suppresses server writes. Its body cover leaves only
public native tabs/navigation and owned controls visible; use `--synthetic-ime`.
An owned message-thread return refuses Back if its native reply field is not
empty, so existing drafts are never accepted, submitted or replaced.
`BoostFilteredFeedUiDeviceTest` uses one explicitly owned subreddit/paginator;
native content-type filtering must be distinguished from upstream universal or
keyword filtering when checking the filtered-page Snackbar/automatic continuation.
Its `mode=happy/off/budget/duplicate/end/mixed` cases count only that owned paginator;
`manual-reset=true` additionally physically clicks the displayed native action in
budget/duplicate modes. Accepted pages clear the consecutive quota; exhaustion
must retain it without clearing the native cursor. `mode=surfaces` needs
`--synthetic-ime`; combine `header=true/false` with both system navigation modes.

`BoostNativeUploadHandoffDeviceTest` uses generated owned files and rejects native
asset-registration POSTs locally before wire. It must never return a usable S3
policy or submit content. Native failure `(Exception, String)` permits a null
String; cached owned gallery assets exercise success without uploading.
`BoostDiagnosticsUiDeviceTest` temporarily selects an owned report store, masks
real fatal rows and disables positive deletion before cancelling native dialogs.
It does not relax disposable-only deletion-suite safeguards.

Optional `gif=true` archive coverage needs `inline-animation.gif`; `redirect=true`
also needs an owned reverse/loopback server at port18766 serving
`/owned-album-start` as302 to `/owned-album-final` with synthetic archived album
HTML. Those routes must reject credentials and never forward external requests.
Native IME preview fixtures use unique owned media URLs so an old cached error
image cannot satisfy a drawable-only check. Force-stop discards their Glide client.
Do not run the optional native OS-copy branch against an unknown private clipboard:
first obtain an explicit harmless-clipboard authorization or record the branch as
blocked/user-skipped, never as passed. Hidden-API bypass is not a safe clipboard mock.
After that authorization, `BoostNativeLinkActionsDeviceTest --arg
copy-system-authorized=true` physically invokes native Copy for generated public
URLs. It never reads the initial clipboard: verification waits for the native
action's OS clipboard-change notification before reading the newly generated
result. It checks unchecked/checked, reopened, feature-off, no-query and encoded
query/fragment cases, and leaves only the last generated public fixture URL.

`BoostOptionalSettingsDeviceTest` checks the actual installed preference tree.
Any diagnostic deselection APK must be labelled nonfinal, retain the exact
authentication options/signing identity, and be replaced by the verified final
APK in `finally`; it never authorizes uninstalling or clearing the user's app.

## Boost navigation device tests

On Android 11 or newer, install Boost 1.14.5 with the standard bottom-navigation
and navigation-overlap patches. Run this fixture in both gesture and three-button
navigation modes. It checks that stale system-bar surfaces cannot cover the native
controls, that surfaces follow changing and zero bottom insets, and that disabling
navigation survives later inset dispatches. Changed preferences are restored.

```sh
python3 -B test/run_device_tests.py \
  --sdk "$ANDROID_HOME" --serial "$ANDROID_SERIAL" \
  --package com.rubenmayayo.reddit \
  --suite app.patcheddit.fixture.BoostNavigationInsetsDeviceTest \
  --source test/device/BoostNavigationInsetsDeviceTest.java \
  --keystore /path/to/boost-test-key.p12
```

The test key must match the installed APK's signature.

❤️ Thank you for considering contributing to Patcheddit
