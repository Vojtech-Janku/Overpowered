# Running Overpowered in public

One small Linux server runs everything with Docker:
- **Postgres** holds the data;
- **the app** is the Spring Boot jar, which serves the API and the pages;
- **Caddy** handles HTTPS: it gets a free certificate from Let's Encrypt, renews it, and passes
  each request on to the app.

The app must run all the time. A job checks every 15 minutes whose day has ended, and it judges
only the day just past, so a server that sleeps would skip days.

This guide uses a free Oracle Cloud server and a free DuckDNS address. From step 4 on, the
same steps work on any Ubuntu server, e.g. a Hetzner Cloud server for about €4–5 a month.

## 1. An Oracle Cloud account

1. Sign up for Oracle Cloud Free Tier. It needs a card to check who you are.
2. Pick the **home region** close to your players, e.g. *Germany Central (Frankfurt)*. It cannot be
   changed later, and the free Arm servers exist only in the home region.
3. Oracle may **reclaim (stop) free servers that sit idle**, i.e. whose CPU stays under 20% for 7
   days, and this app is idle most of the time. The usual way out is to upgrade the account to
   **Pay As You Go** (*Billing & Cost Management → Upgrade and Manage Payment*). The free resources
   stay free. Before you upgrade, check Oracle's current Free Tier pages to see whether this still
   holds.
4. Set a budget alert at €1 (*Billing & Cost Management → Budgets*). Then you hear about any
   charge at once.

## 2. The server

*Compute → Instances → Create instance:*
- **Image:** Canonical Ubuntu 24.04.
- **Shape:** *Ampere → VM.Standard.A1.Flex*, 2 OCPUs and 12 GB of memory. That fits in the free
  allowance with room to spare. The tiny AMD "micro" shape has 1 GB, too little for Java and
  Postgres together.
- **Networking:** a new virtual cloud network with a public subnet, and *Assign a public IPv4
  address* on.
- **SSH keys:** download the generated private key, or paste your own public key.

If Oracle answers *Out of capacity*, try another availability domain, or try again later.

Note the server's **public IP address**. It stays the same as long as you don't delete the server.

Connect from your computer: `ssh -i <key file> ubuntu@<public IP>`.

## 3. Open the web ports (Oracle only)

Oracle blocks web traffic in two places, and both must let ports 80 and 443 through.

1. **In the console:** *Networking → Virtual cloud networks → your network → Security* (or the
   subnet's *Default Security List*). Add two ingress rules: source `0.0.0.0/0`, TCP, destination
   port `80`, then the same with `443`.
2. **On the server**, whose Ubuntu image has its own firewall rules. Do this before installing
   Docker, so the saved rules don't pick up Docker's:

   ```bash
   sudo iptables -I INPUT -p tcp -m multiport --dports 80,443 -m state --state NEW -j ACCEPT
   sudo netfilter-persistent save
   ```

## 4. Docker and the code

```bash
sudo apt-get update && sudo apt-get install -y docker.io docker-compose-v2 docker-buildx git
sudo usermod -aG docker ubuntu   # then log out and back in, so `docker` works without sudo
git clone https://github.com/Vojtech-Janku/Overpowered.git
cd Overpowered
```

The server runs the `main` branch. An update (step 9) brings in whatever was last merged into it.

Ubuntu installs its security updates on its own. Reboot now and then with `sudo reboot`; Docker
starts the app again by itself.

## 5. A free address: DuckDNS

1. Sign in at duckdns.org and add a subdomain, e.g. `overpowered` → `overpowered.duckdns.org`.
2. Put the server's public IP in its *current ip* field and save. The IP doesn't change, so
   nothing has to update it later.

## 6. Settings

```bash
cp deploy/.env.example deploy/.env
openssl rand -base64 32   # copy into POSTGRES_PASSWORD
openssl rand -base64 48   # copy into REMEMBER_ME_KEY
nano deploy/.env          # and set SITE_ADDRESS=overpowered.duckdns.org
```

`deploy/.env` holds the passwords. It stays on the server and is never committed.

## 7. Start it

```bash
docker compose -f deploy/compose.prod.yaml up -d --build
docker compose -f deploy/compose.prod.yaml logs -f app   # Ctrl+C to stop watching
```

The first build takes a few minutes. If it stops with `429 Too Many Requests`, the server the
Java libraries come from (Maven Central) is turning away downloads for a while: wait a few
minutes and run the same command again.

When the log says `Started OverpoweredApplication`, open
`https://<your address>` and register. If the certificate is not ready yet, Caddy explains why in
`docker compose -f deploy/compose.prod.yaml logs caddy`. The cause is usually a closed port 80 or
an address that doesn't point at the server yet.

## 8. Backups

`deploy/backup.sh` saves a dump of the database to `~/overpowered-backups` and keeps the last 14
days. Run it once by hand, then every night from cron:

```bash
./deploy/backup.sh
crontab -e   # add the line below
30 3 * * * /home/ubuntu/Overpowered/deploy/backup.sh >> /home/ubuntu/overpowered-backups/backup.log 2>&1
```

The backups sit on the same server, so they don't survive losing it. Copy one to your own
computer now and then:

```bash
scp -i <key file> 'ubuntu@<public IP>:overpowered-backups/*.dump' .
```

The restore command is at the top of `backup.sh`.

## 9. Updating

```bash
~/Overpowered/deploy/update.sh
```

It makes a backup, fetches the latest `main`, rebuilds, restarts, and waits until the site answers.
Players stay logged in through a restart: the login cookie lasts 30 days.

**From a phone.** Once this is set up, open the repository in the GitHub app or on github.com, then
*Actions → Update the server → Run workflow*. It runs the same script. Nothing updates on its own.

Set it up once, from a computer:

1. On the server, run `~/Overpowered/deploy/phone-key.sh`. It makes a new SSH key that can start the
   update and nothing else, and prints it.
2. On github.com, in the repository: *Settings → Secrets and variables → Actions → New repository
   secret*. Name: `SERVER_KEY`. Secret: everything the script printed between the two lines.

Only people with write access to the repository can press the button. The repository is public, so
anyone can read what the update prints; it prints no secrets and nothing from the app's log. To take
the key away, delete the line that ends in `overpowered-update` from `~/.ssh/authorized_keys` on the
server.

## 10. Your own domain

1. Buy the domain from any domain seller.
2. In its DNS settings, delete the seller's parking records and add an `A` record with an empty
   host (the domain itself) pointing at the server's public IP.
3. Wait until the domain leads to the server. On the server, `getent ahostsv4 <your domain>` must
   show its public IP and nothing else. Switching earlier takes the site down until it does.
4. In `deploy/.env`, set `SITE_ADDRESS` to the domain and `REDIRECT_FROM` to the old address. Keep the
   old address at DuckDNS, so its links go on working.
5. Run `~/Overpowered/deploy/update.sh`. Caddy gets a certificate for the new name.

Players log in once more at the new address, and install the app on their phone again from there.

## 11. A forgotten password

**For one player, without any setup.** This prints a link that sets a new password. It works once,
within a day. Send it to that player only, because whoever opens it gets the account:

```bash
~/Overpowered/deploy/reset-link.sh <username>
```

**So that players can help themselves,** the game needs to send email. Then the login page offers
*Forgot it?*, a new player gives an email when registering, and a confirmed email works
as a login too. Players from before keep their nickname and get a small dot on the person in the top
bar until they add an email. This takes your own domain (step 10) and a free account at
[Resend](https://resend.com):

1. At Resend, *Domains → Add domain*: your domain. It shows a few DNS records. Add them where you
   bought the domain, and wait until Resend says *Verified*.
2. *API keys → Create API key*: permission *Sending access*, for your domain only. Resend shows the
   key once.
3. On the server, put it into `deploy/.env` as `MAIL_PASSWORD=<the key>` and nowhere else.
4. Run `~/Overpowered/deploy/update.sh`, add your own email in the settings (the person
   in the top bar) and confirm it.

If no email comes, look into the spam folder first, then for `Could not send` in
`docker compose -f deploy/compose.prod.yaml logs app`. Emails come from `noreply@<your domain>`.

## 12. "Continue with Google"

The login and the registration page offer it once the server has two keys from Google. They are free.
Google moves these pages around now and then, so a name may differ a little:

1. Open <https://console.cloud.google.com> with your own Google account and make a project, for
   example *Overpowered*.
2. Search for *Google Auth Platform* at the top and press *Get started*. App name: *Overpowered*.
   Your email goes in as both the support and the contact address. Audience: *External*.
3. *Clients → Create client*, of the type *Web application*. Under *Authorized redirect URIs* add this
   address, exactly, with your own domain in it:

   ```
   https://<your address>/login/oauth2/code/google
   ```

4. Google then shows a *client ID* and a *client secret*, the secret only this once. On the server,
   put them into `deploy/.env` as `GOOGLE_CLIENT_ID=<the ID>` and `GOOGLE_CLIENT_SECRET=<the secret>`
   and nowhere else.
5. *Audience → Publish app*. Until then only people you list there as test users can log in.
6. Run `~/Overpowered/deploy/update.sh` and try the button.

The game asks Google only for the email address. It keeps that and the number of the Google account,
and no other player sees either.

If Google's page says `redirect_uri_mismatch`, the address from point 3 is not the same to the letter;
a correction can take a few minutes to work. If the game says that Google did not log you in, look
for `Login with Google failed` in `docker compose -f deploy/compose.prod.yaml logs app`. After a move
to another domain (step 10), add its address in point 3 too.

## 13. Looking into the database

```bash
~/Overpowered/deploy/psql.sh
```

It opens PostgreSQL's own command line. `\dt` lists the tables, `\d app_user` shows what one holds,
`\q` leaves, and anything that ends with a `;` is SQL:

```sql
SELECT username, display_name, class_code FROM app_user ORDER BY created_at;
```

A change is made at once and can't be undone, so run `./deploy/backup.sh` before one. Passwords can't
be read there: the database holds only their hashes.
