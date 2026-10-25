# Building and Installing the APK from a Phone Browser

This guide explains how to build the APK using GitHub Actions and install it directly on your Android phone, using only your phone's web browser.

---

## Step 1: Push the Project to GitHub from AI Studio

1. In your phone's browser inside the AI Studio session:
   - Tap the project menu icon (three dots or gear icon in the top header).
   - Select **"Export"** or **"Push to GitHub"**.
2. If prompted, authorize your GitHub account.
3. Choose a repository name (e.g., `chess-analysis`) and select your repository visibility (Public or Private).
4. Tap **"Push"** / **"Create repository"**.
   - AI Studio pushes the complete project source code to your GitHub repository.
   - Note: Native binaries and neural network weights are excluded from git via `.gitignore` to keep the repository lightweight and fast.

---

## Step 2: Run the GitHub Actions Build Workflow

1. Open your mobile browser and navigate to your GitHub repository:
   `https://github.com/<your-username>/<your-repo-name>`
2. Tap the **Actions** tab:
   - *Tip:* If the Actions tab is hidden in the mobile view, tap the **"..."** overflow menu at the top or request **"Desktop site"** in your browser menu.
3. In the left workflow list, tap **"Build Debug APK"**.
4. You will see a box with **"Run workflow"**:
   - Tap **"Run workflow"**.
   - Keep branch as `main` (or default branch).
   - Tap the green **"Run workflow"** button.
   *(Note: Any new code push also automatically triggers this workflow).*
5. The build will start running (takes about 2 to 4 minutes). During the build:
   - GitHub Actions sets up JDK 21 and Android SDK.
   - The workflow compiles Stockfish 19 from the official source (tag `sf_19`, GPLv3, <https://github.com/official-stockfish/Stockfish/tree/sf_19>) for both ARM64 (`arm64-v8a`) and ARMv7 (`armeabi-v7a`), bundles the official neural network `nn-1a298aa575a0.nnue` into app assets, and runs `./gradlew assembleDebug`.
6. Refresh the page until the workflow run shows a green checkmark (**Passed**).

---

## Step 3: Download the APK Artifact

1. Tap on the completed workflow run title (e.g. `Build Debug APK` or commit message).
2. Scroll down to the bottom of the summary page to the **Artifacts** section.
3. Tap on **`chess-analysis-debug-apk`**.
   - Your browser will download `chess-analysis-debug-apk.zip` to your phone's **Downloads** folder.
4. Open your phone's file manager (such as **Files by Google**, **Samsung My Files**, or any zip manager).
5. Locate `chess-analysis-debug-apk.zip` in **Downloads** and tap **Extract** (or unzip).
6. Inside the extracted folder, you will find **`app-debug.apk`** containing the Stockfish 19 engine and the official NNUE brain file.

---

## Step 4: Install the APK on Your Android Phone

1. Tap on **`app-debug.apk`** in your file manager.
2. If your phone shows the security prompt:
   > *"For your security, your phone currently isn't allowed to install unknown apps from this source"*
   - Tap **Settings** in the dialog.
   - Turn ON the toggle for **"Allow from this source"** for your file manager or browser.
   - Tap the **Back** button.
3. In the confirmation dialog (*"Do you want to install this app?"*), tap **Install**.
4. If Google Play Protect displays a scan prompt, tap **"Install anyway"** (this is a standard debug development build).
5. Once installation finishes, tap **Open**.
6. On startup, go to **Settings > Engine Diagnostics** to verify:
   - Engine ID: `Stockfish 19`
   - Self-test benchmark running depth 12 start position
   - Real-time nodes per second (NPS)
