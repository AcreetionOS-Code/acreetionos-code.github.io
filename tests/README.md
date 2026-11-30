# Site test pipeline

One command builds the site and tests it, locally and in CI:

```bash
pip install playwright==1.65.0 && playwright install firefox   # once, for the browser suite
python3 scripts/run-tests.py                # everything
python3 scripts/run-tests.py --skip-rendered  # static suites only
```

Results land in `test-results/`: a plain-language `summary.md`, one JSON
file per suite, and a screenshot of every rendered page/width cell.
The GitHub workflow `.github/workflows/site-ci.yml` runs the same
command on every pull request and push to main, uploads `test-results/`
as the `site-ci-results` artifact, and posts the summary as a PR
comment. **The job fails when a suite fails** -- red means the tests
found something; read the summary before assuming the pipeline broke.

## What is checked

| Suite | File | What it proves |
|---|---|---|
| Build | `scripts/build.py` | The deployable tree assembles deterministically from the repo -- the same tree staging and production come from. |
| Link integrity | `tests/check_links.py` | Every internal href/src in every page resolves to a file in the built tree. Dead navigation cannot ship silently. |
| Chrome contract | `tests/check_chrome.py` | Every standard page carries the same header/nav pattern (`tests/chrome-contract.json`). Deviations are failures unless the page is listed, with a reason, in `tests/chrome-allowlist.txt`. |
| Sitemap | `tests/check_sitemap.py` | Every sitemap URL exists in the tree, and every indexable page is in the sitemap. |
| Rendered | `tests/rendered_smoke.py` | Key pages in headless Firefox at 360/768/1920 widths and a 200%-zoom equivalent: HTTP 200, no uncaught JS errors, no horizontal overflow, header visible, the header Status link clickable via `elementFromPoint`, and the mobile hamburger NOT visible at desktop widths (the #709 regression). Console resource errors are warnings, not failures -- they depend on the network, not the page. |

## The chrome contract has two eras

`tests/chrome-contract.json` holds a `current` mode (sidebar.css +
sidebar.js + `header.page-header`) and a `pill` mode (pill-nav.css +
`.pill-nav` required; sidebar.css/sidebar.js/#hamburger/#sidebar
forbidden). When the navigation redesign (#711) merges, flip
`active_mode` to `pill` **in the same change** -- the new contract is
then enforced from the first merged page.

## Allowlist policy

`tests/chrome-allowlist.txt` is the only way a page may deviate from
the chrome contract, and every entry must carry a reason. Redirect
stubs, archived newsletters, and other standalone documents belong
there; a public page that simply lost its navigation does not -- that
is a failure to fix, not an entry to add.
