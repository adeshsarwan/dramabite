"""Generate the static websites for DramaSip, DramaNibble and DramaMunch.

Each app gets its own domain (<slug>.app) with: home, privacy policy, terms of use,
support, account deletion, and app-ads.txt. The operator shown is the Google Play
developer account that publishes the app.

Run:  python3 build.py   -> writes ./<slug>/ folders ready for Cloudflare Pages.
"""
import html
import pathlib
import re
import shutil

import markdown

ROOT = pathlib.Path(__file__).parent
LAST_UPDATED = "2 December 2026"

APPS = {
    "dramasip": dict(
        name="DramaSip", package="com.dramasip.thebes.app", domain="dramasip.app",
        developer="MVVR Games", city="Bangalore, India",
        accent="#8E5CF7", accent2="#C9A7FF", bg="#10083A",
        tagline="Bite-size dramas. Big twists.",
        blurb="Short drama series told in quick vertical episodes you can watch anywhere: "
              "love triangles, secret billionaires, family betrayals, sweet revenge and second chances.",
    ),
    "dramanibble": dict(
        name="DramaNibble", package="com.dramanibble.thebes.app", domain="dramanibble.app",
        developer="GameBuzz Media", city="Bangalore, India",
        accent="#0E9F92", accent2="#7FE3D8", bg="#0B1D2A",
        tagline="Mini drama shows, one nibble at a time.",
        blurb="Binge-worthy mini drama shows in 1-3 minute vertical episodes: romance, revenge, "
              "hidden identities and cliffhangers in every episode.",
    ),
    "dramamunch": dict(
        name="DramaMunch", package="com.dramamunch.thebes.app", domain="dramamunch.app",
        developer="Sujatha S", city="Bangalore, India",
        accent="#F05A1A", accent2="#FFB38A", bg="#1A0F0A",
        tagline="Short drama series to munch on.",
        blurb="Gripping short drama series in quick vertical episodes: fast stories, big emotions "
              "and a twist in every episode.",
    ),
}

APP_ADS = (ROOT / "app-ads.txt").read_text()


def privacy_md(a):
    c = a["contact"]
    return f"""
## 1. Who we are and what this policy covers

This Privacy Policy explains how **{a['name']}** (Android package `{a['package']}`, "the App") handles information. The App is published on Google Play by **{a['developer']}** ("we", "us", "our"), {a['city']}. For any privacy question or request about the App, contact us at [{c}](mailto:{c}).

The App lets you watch short-form drama series made of 1–3 minute vertical episodes. It is free to use with advertising. Optional in-app purchases (coin packs and time-limited Premium passes) are sold through Google Play.

## 2. Information we collect

**Account information (optional).** You can use the App without an account. If you choose to sign in with Google or with your phone number, Firebase Authentication provides us with a user ID and, depending on the method, your name, email address, profile photo URL and/or phone number. A one-time code may be sent by SMS to verify a phone number.

**Content you create in the App.** If you sign in, your watch list (My List), continue-watching position, episode progress, coin balance, Premium pass status and a record of coin purchases and spending are stored in Google Cloud Firestore and linked to your user ID so they are available across sessions and devices.

**Purchases.** Purchases are processed by Google Play Billing. We receive the product purchased, a purchase token, order identifiers, price and currency so we can grant the coins or pass you bought. We do not receive or store your card or other payment-method details.

**Device and usage information.** When you use the App, we and our service providers automatically collect device and app information such as device model, operating system version, language, app version, the Android advertising ID and Firebase installation identifiers, approximate location (country) derived from your IP address, app interactions (screens viewed, episodes watched, ads shown and clicked, onboarding steps) and crash and performance logs.

**Notifications.** If you allow notifications, Firebase Cloud Messaging assigns a messaging token to your device so we can send notifications about new episodes and features.

We do not collect your contacts, photos, files, precise GPS location, messages or microphone audio.

## 3. How we use information

- To provide the App: playing episodes, signing you in, syncing My List and progress, unlocking episodes and granting purchased coins and Premium passes.
- To show content and prices that are available in your country.
- To show advertising that keeps the App free, including rewarded ads that unlock episodes, and to measure ad performance.
- To understand how the App is used and improve it (analytics) and to measure where installs come from (attribution).
- To diagnose crashes, keep the App secure and prevent fraud or abuse.
- To send notifications you have allowed.
- To comply with legal obligations and respond to your requests.

## 4. Advertising and attribution

The App shows ads from **Google AdMob** and its mediation partners (which may include networks such as Pangle, Meta Audience Network, Liftoff/Vungle and Bigo Ads configured through AdMob). These providers can use the advertising ID, IP address, device information and ad interactions to serve, cap and measure ads and, where permitted, to personalise them.

We use **Adjust** and the **Meta (Facebook) SDK** to attribute installs and measure in-app events such as ad revenue and purchases. These providers receive the advertising ID, IP address, device information and event data.

Where the law requires consent for personalised advertising (for example in the EEA, UK and Switzerland), ads are requested in line with that requirement, and non-personalised ads may be shown instead. You can reset or delete your advertising ID, or opt out of ads personalisation, in your device settings (Settings → Google → Ads, or Settings → Privacy → Ads).

## 5. Service providers we use

- **Google Firebase**: Authentication, Cloud Firestore, Analytics, Crashlytics, Cloud Messaging and Remote Config ([Firebase privacy information](https://firebase.google.com/support/privacy)).
- **Google Play Billing** for purchases ([Google Privacy Policy](https://policies.google.com/privacy)).
- **Google AdMob** and its mediation partners for advertising ([How Google uses information from apps](https://policies.google.com/technologies/partner-sites)).
- **Adjust** for attribution ([Adjust privacy policy](https://www.adjust.com/terms/privacy-policy/)).
- **Meta** for attribution and advertising ([Meta privacy policy](https://www.facebook.com/privacy/policy/)).
- Content-delivery and API servers that stream episodes and look up your approximate country from your IP address.

These providers process information on our behalf or under their own terms and privacy policies.

## 6. Sharing and selling

We do not sell your personal information. We share information only with the service providers listed above to operate the App, when you ask us to, to protect our rights and users, or when required by law. Advertising and attribution partners may use information as described in Section 4.

## 7. Data security and retention

Information is encrypted in transit using HTTPS. Account data, My List, progress, coin balance and purchase records are kept until you delete your account or ask us to delete them. Analytics, attribution, advertising and crash data are kept according to the retention settings of the providers above (typically up to 14 months for Firebase Analytics). We may keep limited purchase records for longer where needed for tax, accounting or legal reasons.

## 8. Delete your account and data

You can delete your {a['name']} account and the data linked to it at any time. See [Delete your account](/delete-account) for the steps. Uninstalling the App removes data stored on your device but does not delete your account.

## 9. Your choices and rights

You can use the App without signing in, decline notifications, reset your advertising ID and opt out of personalised ads in device settings. Depending on where you live, you may have rights to access, correct, delete, restrict or object to processing of your personal information, and to data portability. To exercise them, email [{c}](mailto:{c}). You can also complain to your local data-protection authority.

## 10. Children

The App is intended for users aged 18 and over and is not directed to children. We do not knowingly collect personal information from children. If you believe a child has provided us with personal information, contact us and we will delete it.

## 11. International processing

Our service providers may process information in countries other than yours, including the United States, under appropriate safeguards such as standard contractual clauses.

## 12. Changes to this policy

We may update this policy. The latest version and its date are always available on this page. If changes are significant, we will notify you in the App or by other appropriate means.

## 13. Contact

{a['developer']}, {a['city']} · [{c}](mailto:{c}) · [https://{a['domain']}](https://{a['domain']})
"""


def terms_md(a):
    c = a["contact"]
    return f"""
## 1. Agreement

These Terms of Use govern your use of **{a['name']}** (Android package `{a['package']}`, "the App"), published by **{a['developer']}** ("we", "us"). By installing or using the App you agree to these Terms and to our [Privacy Policy](/privacy-policy). If you do not agree, do not use the App.

## 2. Eligibility

You must be at least 18 years old, or the age of majority where you live, to use the App.

## 3. The service

The App streams short-form drama series. Content, features, prices and availability may differ by country and may change, be added or be removed at any time. We do not guarantee that any particular series or episode will remain available.

## 4. Accounts

Signing in is optional. If you sign in with Google or a phone number, you are responsible for activity on your account and for keeping your sign-in method secure. We may suspend or close accounts that break these Terms.

## 5. Coins, Premium passes and purchases

- Coins and Premium passes are sold through **Google Play** and are subject to the [Google Play Terms of Service](https://play.google.com/about/play-terms/).
- **Coins** are a virtual item used to unlock episodes in the App. They have no cash value, cannot be transferred or exchanged for money, and are tied to your account.
- **Premium passes** (7-day, 30-day or 1-year) are one-time purchases that unlock episodes and remove ads for the pass period. They do **not** renew automatically.
- Prices are shown in the App and on the Google Play payment sheet before you pay, in your local currency and including applicable taxes.
- Refunds are handled by Google Play under its refund policies. Contact [{c}](mailto:{c}) if a purchase did not arrive in your account.
- Unused coins and remaining pass time are lost if your account is deleted or closed for breach of these Terms.

## 6. Advertising

The App is free to use and shows ads, including optional rewarded ads that unlock episodes. Ads are provided by third parties; we are not responsible for their content or for third-party websites or apps they link to.

## 7. Acceptable use

You agree not to copy, record, download, redistribute or publicly perform content from the App; circumvent locks, payments or ads; reverse engineer the App except where the law allows; use bots or automated means to access the App or generate ad interactions; or use the App unlawfully.

## 8. Intellectual property

The App and its content are owned by us or our licensors and are protected by intellectual-property laws. We grant you a personal, non-exclusive, non-transferable, revocable licence to use the App for private, non-commercial viewing.

## 9. Disclaimers and limitation of liability

The App is provided "as is" and "as available". To the extent permitted by law, we disclaim implied warranties and are not liable for indirect, incidental or consequential damages, and our total liability is limited to the amount you paid in the App in the 12 months before the claim. Nothing in these Terms limits rights you have under consumer-protection law that cannot be excluded.

## 10. Termination

You can stop using the App at any time and delete your account as described on [Delete your account](/delete-account). We may suspend or end access if you break these Terms or if we discontinue the App.

## 11. Changes

We may update these Terms. The current version and date are always on this page. Continuing to use the App after changes take effect means you accept the updated Terms.

## 12. Contact

Questions about these Terms: [{c}](mailto:{c}) · {a['developer']}, {a['city']}
"""


def delete_md(a):
    c = a["contact"]
    subj = (a["name"] + " account deletion").replace(" ", "%20")
    return f"""
This page explains how to delete your **{a['name']}** account (published on Google Play by **{a['developer']}**) and the data linked to it.

## How to request deletion

1. Email [{c}](mailto:{c}?subject={subj}) with the subject **"{a['name']} account deletion"**.
2. Send it from the email address you signed in with, or include the phone number you signed in with, so we can find your account.
3. We confirm your request and delete your account within **30 days**.

## What is deleted

- Your sign-in profile (user ID, name, email address or phone number, profile photo URL)
- My List, continue-watching position and episode progress
- Coin balance, Premium pass status and the in-app record of purchases and coin spending
- Notification tokens linked to your account

Unused coins and any remaining Premium pass time are lost when your account is deleted.

## What may be kept

- Purchase records that Google Play or the law requires us to keep for tax, accounting or fraud prevention, for the period the law requires.
- Aggregated or de-identified analytics that no longer identify you.

## Delete some data without deleting your account

To delete specific data only (for example your watch history), email [{c}](mailto:{c}) and tell us what you want removed.

Uninstalling the App removes data stored on your device but does not delete your account.
"""


def support_md(a):
    c = a["contact"]
    return f"""
Need help with **{a['name']}**? Email us at [{c}](mailto:{c}) and we usually reply within 2 business days.

Please include:

- What happened, and the steps that led to it
- Your phone model and Android version
- The App version (Profile → Settings, or Google Play → {a['name']} → About this app)
- For purchase issues: the Google Play order number (it starts with **GPA.**) from your Google Play receipt email

## Common questions

**A purchase did not arrive.** Close and reopen the App while signed in to the same account. If the coins or pass still don't appear, email us the order number.

**How do I get a refund?** Refunds for Google Play purchases are handled by Google Play: open [play.google.com/store/account/orderhistory](https://play.google.com/store/account/orderhistory), find the order and choose **Request a refund**.

**Do Premium passes renew automatically?** No. Premium passes are one-time purchases for a fixed period and never renew.

**How do I delete my account?** See [Delete your account](/delete-account).

**Privacy and terms:** [Privacy Policy](/privacy-policy) · [Terms of Use](/terms)
"""


CSS = """
*{box-sizing:border-box}body{margin:0;font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,Helvetica,Arial,sans-serif;
background:var(--bg);color:#ECE9F5;line-height:1.6}a{color:var(--accent2)}
header{display:flex;align-items:center;justify-content:space-between;padding:18px 24px;max-width:960px;margin:0 auto}
.brand{display:flex;align-items:center;gap:10px;font-weight:700;font-size:20px;color:#fff;text-decoration:none}
.logo{width:36px;height:36px;border-radius:10px;background:var(--accent);display:grid;place-items:center;color:#fff;font-size:18px}
nav a{color:#CFC8E6;text-decoration:none;margin-left:18px;font-size:15px}nav a:hover{color:#fff}
main{max-width:860px;margin:0 auto;padding:8px 24px 64px}
.hero{text-align:center;padding:64px 0 40px}.hero h1{font-size:44px;line-height:1.15;margin:0 0 16px;color:#fff}
.hero h1 span{color:var(--accent2)}.hero p{font-size:18px;color:#CFC8E6;max-width:620px;margin:0 auto 28px}
.btn{display:inline-block;background:var(--accent);color:#fff;text-decoration:none;padding:14px 26px;border-radius:999px;font-weight:600}
.cards{display:grid;grid-template-columns:repeat(auto-fit,minmax(220px,1fr));gap:16px;margin-top:40px}
.card{background:rgba(255,255,255,.06);border:1px solid rgba(255,255,255,.08);border-radius:16px;padding:20px}
.card h3{margin:0 0 6px;color:#fff;font-size:17px}.card p{margin:0;color:#CFC8E6;font-size:15px}
.doc h1{color:#fff;font-size:32px;margin:32px 0 4px}.doc .meta{color:#A79FC4;font-size:14px;margin-bottom:24px}
.doc h2{color:#fff;font-size:20px;margin-top:32px}.doc code{background:rgba(255,255,255,.08);padding:1px 6px;border-radius:6px}
footer{border-top:1px solid rgba(255,255,255,.08);color:#A79FC4;font-size:14px;text-align:center;padding:24px}
footer a{color:#CFC8E6;margin:0 8px}
@media(max-width:600px){.hero h1{font-size:32px}nav a{margin-left:10px;font-size:14px}}
"""


def page(a, title, body, desc):
    store = f"https://play.google.com/store/apps/details?id={a['package']}"
    return f"""<!doctype html>
<html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>{html.escape(title)}</title>
<meta name="description" content="{html.escape(desc)}">
<style>:root{{--accent:{a['accent']};--accent2:{a['accent2']};--bg:{a['bg']}}}{CSS}</style>
</head><body>
<header><a class="brand" href="/"><span class="logo">▶</span>{a['name']}</a>
<nav><a href="/support">Support</a><a href="/privacy-policy">Privacy</a><a href="/terms">Terms</a></nav></header>
<main>{body}</main>
<footer>© 2026 {html.escape(a['developer'])} · {html.escape(a['city'])} · <a href="mailto:{a['contact']}">{a['contact']}</a><br>
<a href="/privacy-policy">Privacy Policy</a><a href="/terms">Terms of Use</a><a href="/delete-account">Delete account</a><a href="{store}">Google Play</a></footer>
</body></html>
"""


def doc(a, title, md):
    body_html = markdown.markdown(md, extensions=["extra"])
    # give headings stable ids for deep links
    body_html = re.sub(r"<h2>(.*?)</h2>",
                       lambda m: f'<h2 id="{re.sub(r"[^a-z0-9]+", "-", m.group(1).lower()).strip("-")}">{m.group(1)}</h2>',
                       body_html)
    return f'<article class="doc"><h1>{html.escape(title)}</h1><div class="meta">{a["name"]} · Last updated {LAST_UPDATED}</div>{body_html}</article>'


def home(a):
    store = f"https://play.google.com/store/apps/details?id={a['package']}"
    return f"""<section class="hero"><h1>{a['name']}<br><span>{html.escape(a['tagline'])}</span></h1>
<p>{html.escape(a['blurb'])}</p><a class="btn" href="{store}">Get it on Google Play</a></section>
<section class="cards">
<div class="card"><h3>Vertical episodes</h3><p>Every episode is 1–3 minutes, made for your phone.</p></div>
<div class="card"><h3>Free to watch</h3><p>Watch free with ads, or unlock episodes with coins or a Premium pass.</p></div>
<div class="card"><h3>Pick up where you left off</h3><p>Save shows to My List and continue watching any time.</p></div>
</section>"""


def write(path, content):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(content)


for slug, a in APPS.items():
    a["contact"] = f"support@{a['domain']}"
    out = ROOT / "sites" / slug
    if out.exists():
        shutil.rmtree(out)
    write(out / "index.html", page(a, f"{a['name']}: short drama series", home(a), a["blurb"]))
    write(out / "privacy-policy" / "index.html",
          page(a, f"Privacy Policy | {a['name']}", doc(a, "Privacy Policy", privacy_md(a)), f"{a['name']} privacy policy"))
    write(out / "terms" / "index.html",
          page(a, f"Terms of Use | {a['name']}", doc(a, "Terms of Use", terms_md(a)), f"{a['name']} terms of use"))
    write(out / "delete-account" / "index.html",
          page(a, f"Delete your account | {a['name']}", doc(a, "Delete your account", delete_md(a)), f"Delete your {a['name']} account"))
    write(out / "support" / "index.html",
          page(a, f"Support | {a['name']}", doc(a, "Support", support_md(a)), f"{a['name']} help and contact"))
    write(out / "app-ads.txt", APP_ADS)
    # Cloudflare Pages: old ignia-style paths and short aliases
    write(out / "_redirects",
          "/privacy /privacy-policy 301\n/terms-of-service /terms 301\n/terms-of-use /terms 301\n"
          "/delete /delete-account 301\n/contact /support 301\n")
    print("built", slug)
