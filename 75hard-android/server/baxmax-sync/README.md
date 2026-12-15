# BaxMax cloud sync on Hostinger

One PHP file. No database. Works on any Hostinger plan (shared/web, cloud or VPS with PHP 7.4+).

## What it stores

The app encrypts everything with your passphrase **on the phone** (AES-256-GCM, key from
PBKDF2-SHA256) before uploading. This folder only ever holds scrambled `.bin` files in `data/`,
plus a hash used to check that it's you. Your passphrase never leaves the phone. The last 20
versions are kept.

## Set up (about 5 minutes)

1. **hPanel → Websites → your site → File Manager.** Open `public_html`.
2. Create a folder, e.g. `baxmax`, and upload the 3 files from this folder into it:
   `api.php`, `.htaccess`, `index.html`. (`.htaccess` starts with a dot; if your computer hides it,
   upload the zip and use *Extract* in File Manager.)
3. **hPanel → Security → SSL**: make sure SSL is active for the domain. The app only talks HTTPS.
4. Check it: open `https://yourdomain.com/baxmax/api.php?a=ping` in a browser. You should see
   `{"ok":true,"app":"baxmax-sync","version":1}`.
5. In the app: **More → Cloud backup**. Address `yourdomain.com/baxmax`, pick a passphrase
   (12+ characters, four random words is good), tap **Connect and back up**.

The first phone to connect owns the address. On a second phone, enter the same address and
passphrase.

## If something goes wrong

- *"Nothing found at that address"*: the folder name or domain in the app doesn't match where
  `api.php` is. Try the ping URL above.
- *"Wrong passphrase for this server"*: the passphrase differs from the one first used here.
  After 20 wrong tries from one connection, it waits an hour.
- *Start over* (new passphrase, wipe backups): delete the `data` folder in File Manager.
- From China: pick a nearby Hostinger data centre (Asia) if you can; the site must be reachable
  from your network without a VPN for sync to work there.
