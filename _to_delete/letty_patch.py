"""Wires Letty (beta) into ConfessMain. Run from the ConfessMain root. Idempotent; refuses if an anchor moved."""
import os, sys

GRADLE_MTIME = int(sys.argv[1]) if len(sys.argv) > 1 else 0
J = "app/src/main/java/in/mohammad/ramiz/confess/"
done = []


def patch(path, marker, anchor, insert, after=True):
    s = open(path, encoding="utf-8").read()
    if marker in s:
        done.append(f"= {path} (already)")
        return
    if s.count(anchor) != 1:
        sys.exit(f"!! {path}: anchor not found exactly once:\n{anchor}")
    s = s.replace(anchor, anchor + insert if after else insert + anchor)
    open(path, "w", encoding="utf-8").write(s)
    done.append(f"+ {path}")


# ── ApiClient.letty() ────────────────────────────────────────────────────────
patch(J + "data/api/ApiClient.java", "LettyApi",
      "    private static volatile in.mohammad.ramiz.confess.data.dm.DmApi dmApi;\n",
      "    private static volatile in.mohammad.ramiz.confess.data.letty.LettyApi lettyApi;\n")
patch(J + "data/api/ApiClient.java", "public static in.mohammad.ramiz.confess.data.letty.LettyApi letty()",
      """                if (dmApi == null) dmApi = retrofit(20, true).create(in.mohammad.ramiz.confess.data.dm.DmApi.class);
            }
        }
        return dmApi;
    }
""",
      """
    /** Letty (beta) downloads: manifest + short-lived file links. Letty chats never use the network. */
    public static in.mohammad.ramiz.confess.data.letty.LettyApi letty() {
        if (lettyApi == null) {
            synchronized (ApiClient.class) {
                if (lettyApi == null) lettyApi = retrofit(20, true).create(in.mohammad.ramiz.confess.data.letty.LettyApi.class);
            }
        }
        return lettyApi;
    }
""")

# ── Settings row (only in LETTY_BETA builds) ────────────────────────────────
patch(J + "ui/settings/SettingsActivity.java", "LettyActivity",
      "        b.tour.row.setOnClickListener(v -> in.mohammad.ramiz.confess.ui.tour.Tour.open(this));\n",
      """        // Letty (beta): internal test builds only (LETTY_BETA=true in secrets.properties)
        b.lettyGroup.setVisibility(BuildConfig.LETTY_BETA ? android.view.View.VISIBLE : android.view.View.GONE);
        if (BuildConfig.LETTY_BETA) {
            SettingRows.setup(b.letty, R.drawable.ic_chats, R.string.letty_row);
            SettingRows.chevron(b.letty);
            SettingRows.subtitle(b.letty, R.string.letty_row_sub);
            b.letty.row.setOnClickListener(v -> startActivity(
                    new android.content.Intent(this, in.mohammad.ramiz.confess.ui.letty.LettyActivity.class)));
        }
""")

patch("app/src/main/res/layout/activity_settings.xml", 'android:id="@+id/lettyGroup"',
      """            <TextView
                style="@style/Confess.SectionLabel"
                android:layout_width="wrap_content"
                android:layout_height="wrap_content"
                android:text="@string/settings_section_support" />
""",
      """            <!-- Letty (beta) — shown only in LETTY_BETA builds -->
            <LinearLayout
                android:id="@+id/lettyGroup"
                android:layout_width="match_parent"
                android:layout_height="wrap_content"
                android:orientation="vertical"
                android:visibility="gone">

                <TextView
                    style="@style/Confess.SectionLabel"
                    android:layout_width="wrap_content"
                    android:layout_height="wrap_content"
                    android:text="@string/letty_row" />

                <LinearLayout
                    android:layout_width="match_parent"
                    android:layout_height="wrap_content"
                    android:background="@drawable/bg_plate"
                    android:orientation="vertical">

                    <include
                        android:id="@+id/letty"
                        layout="@layout/view_setting_row" />
                </LinearLayout>
            </LinearLayout>

""", after=False)

# ── Sign-out forgets Letty's persona / loaded model ─────────────────────────
patch(J + "data/session/SessionManager.java", "LettyRuntime",
      "        in.mohammad.ramiz.confess.data.dm.DmStore.wipe(in.mohammad.ramiz.confess.ConfessApp.getAppContext());   // message keys + chats\n",
      "        in.mohammad.ramiz.confess.letty.android.LettyRuntime.onSignedOut(in.mohammad.ramiz.confess.ConfessApp.getAppContext());   // Letty persona + loaded model\n")

# ── Manifest ────────────────────────────────────────────────────────────────
patch("app/src/main/AndroidManifest.xml", "ui.letty.LettyActivity",
      """        <activity
            android:name=".ui.settings.SettingsActivity"
            android:exported="false"
            android:screenOrientation="portrait" />
""",
      """        <!-- Letty (beta): reachable only from Settings in LETTY_BETA builds -->
        <activity
            android:name=".ui.letty.LettyActivity"
            android:exported="false"
            android:screenOrientation="portrait"
            android:windowSoftInputMode="adjustResize|stateHidden" />
        <activity
            android:name=".ui.letty.LettyPacksActivity"
            android:exported="false"
            android:screenOrientation="portrait" />
""")

# ── R8: JNI names must survive minify/repackaging ───────────────────────────
patch("app/proguard-rules.pro", "LettyNative",
      "-keep class in.mohammad.ramiz.confess.data.dm.DmMessage$Data { *; }\n",
      """
# Letty (beta): libletty.so binds these by name.
-keep class in.mohammad.ramiz.confess.letty.android.LettyNative { native <methods>; }
-keep interface in.mohammad.ramiz.confess.letty.android.LettyNative$Sink { *; }
-keepclassmembers class * implements in.mohammad.ramiz.confess.letty.android.LettyNative$Sink { void onPiece(byte[]); }
""")

# ── Gradle (you have uncommitted edits here: only touch it if unchanged since staging) ──
g = "app/build.gradle.kts"
if GRADLE_MTIME and int(os.stat(g).st_mtime * 1000) != GRADLE_MTIME and "lettyBeta" not in open(g).read():
    sys.exit(f"!! {g} changed since it was checked — not touching it. Re-run after telling Claude.")
patch(g, "val lettyBeta",
      'fun secret(key: String): String = secretProperties.getProperty(key, "").trim()\n',
      """
// Letty (beta): internal test builds. LETTY_BETA=true adds the Letty screens and builds llama.cpp
// (needs the NDK + CMake 3.22.1 from the SDK Manager). LETTY_PUBLIC_KEY = base64 Ed25519 public key
// that signs the Letty manifest (ConfessModel p0_keys.py) — public, safe to ship.
val lettyBeta = secret("LETTY_BETA") == "true"
""")
patch(g, 'buildConfigField("boolean", "LETTY_BETA"',
      '        buildConfigField("String", "GIPHY_API_KEY", "\\"${secret("GIPHY_API_KEY")}\\"")\n',
      """
        // Letty (beta)
        buildConfigField("boolean", "LETTY_BETA", lettyBeta.toString())
        buildConfigField("String", "LETTY_PUBLIC_KEY", "\\"${secret("LETTY_PUBLIC_KEY")}\\"")
        if (lettyBeta) {
            ndk { abiFilters += "arm64-v8a" }
            externalNativeBuild { cmake { arguments += listOf("-DANDROID_STL=c++_shared") } }
        }
""")
patch(g, 'path = file("src/main/cpp/CMakeLists.txt")',
      """    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
""",
      """
    if (lettyBeta) {
        externalNativeBuild {
            cmake {
                path = file("src/main/cpp/CMakeLists.txt")
                version = "3.22.1"
            }
        }
        secret("LETTY_NDK_VERSION").takeIf { it.isNotEmpty() }?.let { ndkVersion = it }
        secret("LETTY_NDK_PATH").takeIf { it.isNotEmpty() }?.let { ndkPath = it }
        // llama.cpp loads its CPU variant libs from nativeLibraryDir, so they must be extracted
        packaging { jniLibs { useLegacyPackaging = true } }
    }
""")

print("\n".join(done))
