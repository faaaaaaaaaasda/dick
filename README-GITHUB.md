# Building the plugin with GitHub (no Java or Maven on your computer)

GitHub can compile the plugin for you for free using the workflow in `.github/workflows/build.yml`.

## 1. Put the files on GitHub
Make a free account at github.com, then create a new repository (New > give it a name such as `negative-smp`; private is fine).

**Option A: no tools needed (the small build package).** Unzip `negative-smp-github-build.zip` on your computer. In your new repository click **Add file > Upload files** and drag in everything *inside* the unzipped folder (the folders `.github`, `core`, `plugin` and the file `pom.xml`). If your browser hides the `.github` folder because its name starts with a dot, turn on "show hidden files", or use Option B. GitHub accepts 100 files per upload and this package is 93. Click **Commit changes**.

**Option B: git.** If you have git, in the unzipped full project folder run:
```
git init
git add .
git commit -m "NEGATIVE SMP"
git branch -M main
git remote add origin https://github.com/YOUR-NAME/negative-smp.git
git push -u origin main
```
(The full project also contains the pack art and the verification tools, so a second job named "verify" runs too.)

Either way, the workflow files must end up at `.github/workflows/build.yml` and `.github/workflows/release.yml`.

## 2. Compile
1. Open the **Actions** tab of your repository. If GitHub asks you to enable workflows, click the green button.
2. Pick **Build plugin** on the left, click **Run workflow**, then the green **Run workflow** button. (It also runs by itself every time you push to `main`.)
3. Wait about 1-2 minutes and refresh. A green tick means it compiled.

## 3. Download the jar
Open the finished run, scroll to **Artifacts**, and click **NegativeSMP**. You get a zip containing `NegativeSMP.jar`: unzip it and put the jar in your server's `plugins/` folder. The **NEGATIVE-SMP-Pack** artifact is the resource pack if you uploaded the full project.

## 4. If it fails
This is expected to be possible: the code was only checked against my own copy of the Paper API, so the first real compile may reveal a mismatch.
1. Open the failed run. The **Summary** page at the top lists the first compile errors; the **build-log** artifact has the whole log.
2. Copy the first 20 or so lines starting with `[ERROR]` and send them to me. Each one names a file and line, so fixes are quick.

## 5. Get permanent download links (optional)
Create a release: **Releases > Draft a new release > Choose a tag > type `v1.0.0` > Create new tag > Publish release**. The *Release* workflow then builds again and attaches `NegativeSMP.jar` and `NEGATIVE-SMP-Pack.zip` to the release. Its run summary prints the resource pack's SHA-1, which you need for `server.properties`.

For the resource pack URL you can use the release asset link, for example `https://github.com/YOUR-NAME/negative-smp/releases/download/v1.0.0/NEGATIVE-SMP-Pack.zip`. This kind of link is commonly used for server packs, but I have not been able to test it with a Minecraft client.
