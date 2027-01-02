# Branches and releases

Back to the [README](../README.md) and the [index](INDEX.md). The station works [the same way](https://github.com/lithix-src/aethrf/blob/main/docs/RELEASES.md).

## Contents

- [Branches](#branches)
- [Versions](#versions)
- [Publish one](#publish-one)
- [Run a certain version](#run-a-certain-version)
- [Settings, once](#settings-once)
- [See also](#see-also)

## Branches

- `main` is the only branch that stays, and the default one. Everything arrives through a pull request.
- A branch holds one piece of work, starts from the newest `main`, and is deleted when its pull request is merged. More work gets a new branch.
- There are no release branches. A version is a tag.
- A deleted branch loses nothing: its commits are in `main`, and its pull request has a button that restores it.

GitHub deletes a merged branch by itself, once **Automatically delete head branches** is on (see [Settings](#settings-once)). To see what is left over, and
to tidy your own copy, in PowerShell or any other terminal:

```sh
git fetch --prune origin
git branch -r --merged origin/main       # besides main, only a branch without new commits yet should be here
git branch --merged origin/main          # the same in your copy. "git branch -d NAME" deletes one, and refuses if it is not merged
git push origin --delete NAME            # deletes one on GitHub
```

## Versions

A tag such as `v0.5.0-beta.1` is a version. **It is never moved, deleted or used again.** A mistake gets the next number.

| Looks like | Promises |
| --- | --- |
| No tag | `main` passes all tests |
| `v0.5.0-beta.1` | The same, and something important was not tried on a real phone. The [changelog](../CHANGELOG.md) says what |
| `v0.5.0-rc.1` | Everything in it was tried on a real phone. Only fixes follow |
| `v0.5.0` | A release candidate that was in use for a week without a new serious fault |

MINOR goes up for something new, and PATCH if only faults were fixed. `versionCode` goes up by 1 with every version, also from one beta to the next, because
Android refuses to go back. The first tag is `v0.5.0-beta.1`. The versions before it were never released, and get no tag.

## Publish one

1. On a new branch, set `versionName`, without the `v`, and `versionCode` in `app/build.gradle.kts`. If the three numbers changed, set them in
   `core/build.gradle.kts` and for `aetherrf:core` too.
2. In the changelog, replace “not released yet” at the top with the date. `RepositoryTest` checks that this version is the one that the app has.
3. Run [all tests](DEVELOP.md#build-and-test), and open a pull request.
4. After it is merged, tag that commit of `main`:

   ```sh
   git switch main
   git pull --ff-only
   git status --short                              # has to print nothing
   git tag -a v0.5.0-beta.1 -m "AetherRF for Android 0.5.0-beta.1"
   git push origin v0.5.0-beta.1
   ```

The next change begins a new section in the changelog, with the next version and “not released yet”, and sets that version in the app.

An APK can go with a tag as a GitHub release. Attach it to a **draft** first, signed with [your key](SIGNING.md): once an immutable release is published,
nothing can be added to it. Never attach a debug APK, because each computer signs it with another key.

## Run a certain version

```sh
git fetch --tags
git switch --detach v0.5.0-beta.1       # "git tag" lists them. "git switch main" goes back
```

Then [install it](INSTALL.md) as usual. Android refuses an older version over a newer one, so [uninstall the app first](INSTALL.md#remove-it), and join again.

## Settings, once

An owner sets these on GitHub. Cloud sessions of Claude cannot change settings, and could not delete branches either.

| Where | What |
| --- | --- |
| [Settings, General](https://github.com/lithix-src/aetherrmobile/settings), **Default branch** | `main` |
| The same page, **Pull Requests** | **Automatically delete head branches** |
| The same page, **Releases** | **Enable release immutability**. It covers GitHub releases and their tags from then on |
| [Settings, Rules, Rulesets](https://github.com/lithix-src/aetherrmobile/settings/rules), a new **tag** ruleset | **Active**, target `v*`, with **Restrict updates**, **Restrict deletions** and **Block force pushes**. It covers tags without a GitHub release too |
| The same page, a new **branch** ruleset | **Active**, target the default branch, with **Restrict deletions**, **Require a pull request before merging** and **Block force pushes**. Then nothing gets into `main` past a pull request |

## See also

- [Rules](DEVELOP.md#rules): what holds for every change, whatever its branch.
- [Changelog](../CHANGELOG.md): each version, and what nobody tried in it.
- [Your signing key](SIGNING.md): what a release is signed with.
- [One key for every update](INSTALL.md#one-key-for-every-update): why a new version may not install over the old one.
