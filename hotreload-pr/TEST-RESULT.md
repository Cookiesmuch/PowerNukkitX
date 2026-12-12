# Hot reload PR: test result

## Beta series (main deliverable)

- Base: beta `57042d4be` (chore(deps): bump the minor-and-patch group with 7 updates (#3449))
- Series: 6 patches, applied cleanly with `git am` from the attached `beta-pr/0001`–`0006`
- Exported series: `V:\git\cw-pnx-dev\hotreload-pr\beta-series\` (`git format-patch 57042d4..HEAD`)
- Worktree: `V:\git\cw-pnx-dev\hotreload-pr\beta-wt` (branch `hotreload-beta-test`)
- Diff: 17 files changed, 1291 insertions(+), 3 deletions(-), matches DIFF-STAT.txt
- JDK: 21 (`V:\git\tools\jdk21`), `GRADLE_USER_HOME=V:\git\tools\gradle-home`
- Command: `./gradlew test --console=plain`
- **Result: BUILD SUCCESSFUL. 1587 tests, 0 failures, 0 errors, 0 skipped** (284 result files)
- Run time: 3m 11s
- Gradle configuration cache entry stored with 1 problem (build reported, not a test failure)

Commit authors were reset after the test run with `--reset-author`, using `92349994+Cookiesmuch@users.noreply.github.com`. Only author and committer metadata changed; the tree is the same as the one tested.

## Aa4a77a53 chain (informational)

- Branch base: `aa4a77a53` (not beta). Hot reload commits: `cf77236cf` chain, seven commits from `ba16f1437` through `cf77236cf`
- Worktree: `V:\git\cw-pnx-dev\hotreload-pr\wt` (branch `hotreload-pr-test`)
- JDK: 21
- **Result: BUILD FAILED at `:compileTestJava`, so no tests ran.**
- Cause: `src/test/java/org/powernukkitx/item/MeleeReachTest.java:53–55` references `ItemSpear.MELEE_REACH_SURVIVAL`, which does not exist in main. That test came from melee commit `89eeda9fe`, not from the hot reload commits. It is not part of the beta series.

## Not done

- Not copied to `/mnt/project-files/research/pnx-hot-reload/beta-pr/`: that path is not reachable from the PC.
- Nothing pushed. No PR description written.
