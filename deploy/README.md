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
git clone --branch spec_rebuild https://github.com/Vojtech-Janku/Overpowered.git
cd Overpowered
```

The server runs the `spec_rebuild` branch. An update brings in whatever was last pushed to that
branch. To run a different branch later: `git switch <branch>`, then the update in step 9.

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

`git pull` fetches the latest commits of the branch the server is on, `spec_rebuild`.

```bash
cd ~/Overpowered
git pull
docker compose -f deploy/compose.prod.yaml up -d --build
```

Players stay logged in through a restart: the login cookie lasts 30 days.

## 10. Your own domain later

1. Buy the domain from any domain seller.
2. In its DNS settings, add an `A` record pointing at the server's public IP.
3. Change `SITE_ADDRESS` in `deploy/.env` to the domain.
4. Run `docker compose -f deploy/compose.prod.yaml up -d`. Caddy gets a certificate for the new
   name.
