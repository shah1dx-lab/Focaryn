# Third-party notices

Focaryn uses the open-source components below. They keep their own licences. Focaryn itself is
under [GPL-3.0](LICENSE). The name of each project links to
its repository, where its full licence text is kept.

## In the Android app

| Component | Used for | Licence |
|---|---|---|
| [Kotlin standard library](https://github.com/JetBrains/kotlin) | the language runtime | Apache-2.0 |
| [AndroidX Core, Activity, Lifecycle](https://developer.android.com/jetpack/androidx) | basic Android building blocks | Apache-2.0 |
| [Jetpack Compose](https://developer.android.com/jetpack/compose) (UI, Foundation, Material 3, Material icons core) | the screens | Apache-2.0 |
| [Shizuku API and provider](https://github.com/RikkaApps/Shizuku-API) | only to notice that Shizuku is running (it never runs a command through it) | see the project's repository |

## Inside the app's password-lock bundle (built in CI, `tlock-bundle/`)

| Component | Used for | Licence |
|---|---|---|
| [tlock-js](https://github.com/drand/tlock-js) | drand time-lock encryption | Apache-2.0 or MIT (dual licensed) |
| [buffer](https://github.com/feross/buffer) | a Buffer shim for the browser | MIT |
| [esbuild](https://github.com/evanw/esbuild) | build tool only, not shipped | MIT |

The libraries that tlock-js itself depends on are bundled into the same file. Their licences
are in the `node_modules` folder that `npm install` creates in CI, next to each package.

## Data inside the app

| Component | Used for | Licence |
|---|---|---|
| [Public Suffix List](https://publicsuffix.org/) | finding the registrable domain of a site | MPL-2.0. Copied unchanged to `app/src/main/assets/psl.dat` from <https://github.com/publicsuffix/list> (commit fb7b2f6). That file is its own source. |

## Networks the app talks to

Focaryn is not affiliated with, or endorsed by, any of these services. It uses their public
endpoints only as described in the agreement inside the app: the [drand](https://drand.love)
network (time), F-Droid, Aptoide and Wikidata (name look-ups) and DuckDuckGo (site logos).

## Logos on the About buttons

The GitHub and Ko-fi logo files (`ic_github.xml`, `ic_kofi.xml`) come from Simple Icons
(<https://github.com/simple-icons/simple-icons>, CC0-1.0). The logos are trademarks of GitHub and
Ko-fi and are used only to link to the Focaryn pages there. They are not covered by the GPL.
