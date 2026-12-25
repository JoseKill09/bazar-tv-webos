# Security

Please do not open a public issue for a vulnerability. Use **Security → Report a vulnerability** on GitHub.

## In scope

The background service, the phone web page and pairing, how repositories and IPK files are read and verified, and the self-update.

## Versions covered

Only the latest release of Bazar TV, the one the app and the [install page](https://josekill09.github.io/bazar-tv-webos/) offer.
Older versions get no separate fixes: update first and check whether the problem is still there.

## What to expect

This is a spare-time project kept by one person, so these are intentions and not promises:

- You should get an acknowledgement within about a week. If it takes longer, a short reminder in the same report is welcome.
- I will tell you whether I can reproduce it and what I plan to do. A fix can take from days to a few weeks, depending on the problem.
- The fix goes out as a new release. If you want to be credited in the release notes, say so.
- Please give me a reasonable time before publishing details. If I need more than that, I will say so and why.

## A problem in someone else's app

The behaviour of third-party apps is out of scope: Bazar TV does not audit them, and being listed is not a security audit
(see [List your app](docs/DEVELOPERS.md)). What to do:

- Report it to the app's author, in the Security tab or the issues of its GitHub project.
- If the app comes from another webOS Homebrew repository, report it to the owner of that repository too.
- If it is listed in the Bazar TV index (the `index` branch) and looks malicious or dangerous, use the private report above and
  say which app it is. It can be taken off the list so that nobody is offered it any more. Bazar TV cannot remove it from
  TVs that already have it, or fix the app itself.
