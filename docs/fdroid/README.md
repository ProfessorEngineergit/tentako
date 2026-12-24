# F-Droid submission

`io.github.professorengineergit.tentako.yml` is the metadata file for
[fdroiddata](https://gitlab.com/fdroid/fdroiddata). To submit: fork fdroiddata on GitLab, copy the
file to `metadata/` in the fork, open a merge request, and tick the checklist in its template.

Store texts and screenshots come from `fastlane/metadata/android` in this repository. The build
needs the full hash in `commit:` and finds new versions by their tag, so tag every release `v<versionName>`.

`Binaries` points to the signed F-Droid variant that the Release workflow attaches. It is not called
`.apk`, so that Obtainium and the updater in the app do not pick it.
