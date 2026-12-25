# List your app in Bazar TV

[← README](../README.md)

Bazar TV helps webOS projects get noticed, especially new ones. When your app is approved and the catalogue updates, people who
already use Bazar TV see it on the home screen, under **New since your last visit**, the next time they open the store.
Your IPK is not modified or re-uploaded: every user downloads it from your own GitHub release.

**Already have a webOS Homebrew repository** (an `apps.json` or `repo.json`)? Open an issue with its address.

**Only publish an IPK on GitHub?** You do not need a repository:

1. Attach the `.ipk` to a normal GitHub release (not a draft or pre-release).
2. Add the topic `bazar-tv-app` to your GitHub project.

Projects with the topic are detected within a day, but **the topic is a request, not a publication**: a person looks at
each app before it is listed. Once listed, new releases are picked up automatically, usually within a day.

An app is not listed, or is removed, if:

- its main purpose is to give access to unlicensed content, or it is adult content;
- the IPK is invalid or its ID belongs to another app;
- it is a fork, the IPK is over 300 MB, or its version is not numeric (`1.2.3`);
- it changes its app ID, or the GitHub project is deleted, archived or replaced.

Being listed is not a security audit. Bazar TV publishes the SHA-256 of the file, and the TV checks it before installing.

## Optional: `bazar-tv.json`

Put it in the root of your default branch to say what the IPK cannot:

```json
{ "rootRequired": false, "category": "utility", "summary": "One line about the app" }
```

Categories: `game`, `multimedia`, `homemedia`, `streaming`, `utility`, `system`, `launcher`, `amblight`, `screensaver`.

If the release has several IPK files, one with `1080`, `_all` or `_arm` in its name is preferred, and names with `720`,
`legacy`, `beta`, `x86` and similar are avoided.

## Removal

Are you the author and do not want your app in this index? Add the topic `no-bazar-tv` to your GitHub project: it is left out the
next time the index is rebuilt (twice a day), with no questions asked. Opening an issue works too. Apps that come from another webOS Homebrew repository are
managed by that repository; open an issue here if you want it switched off.

## How it works

[`indice/indice.py`](../indice/indice.py) runs in GitHub Actions and writes `apps.json` to the `index` branch, which the TV
reads like any other repository. The [public list](https://github.com/JoseKill09/bazar-tv-webos/tree/index) is on that branch too. Approved apps are in [`indice/apps.json`](../indice/apps.json).
