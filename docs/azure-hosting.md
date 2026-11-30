# Hosting the server on Azure

This guide runs the authoritative game server on an Azure for Students virtual machine and shares a Windows client
through GitHub Releases. GitHub Actions builds both: the server image goes to GitHub Container Registry (GHCR), and
the Windows client goes to a Release. The VM only pulls and runs the image; it needs Docker but no Java or Maven.

```text
git tag v1.0.0 ──► GitHub Actions ──► ghcr.io/titaliukas/paskutinis-atsiskaitymas-server  ──► Azure VM (port 8080)
                                  └─► Release: PaskutinisAtsiskaitymas-windows.zip        ──► players
```

Public Internet deployment is still not production-ready (see [Play over a LAN](../README.md#play-over-a-lan)):
traffic is plain `ws://`, and there is no authentication. It is suitable for a course demo or play with friends.

## 1. Activate Azure for Students

1. Open <https://azure.microsoft.com/free/students> and sign in with your KTU email.
2. Activation needs no credit card and gives USD 100 of credit for 12 months.
3. Check the remaining credit in the Azure portal under **Education** → **Overview**.

## 2. Create the virtual machine

In the Azure portal, open **Virtual machines** → **Create** → **Azure virtual machine**:

| Field                  | Value                                                                              |
| ---------------------- | ---------------------------------------------------------------------------------- |
| Subscription           | Azure for Students                                                                 |
| Resource group         | New: `game-server-rg`                                                              |
| Virtual machine name   | `game-server`                                                                      |
| Region                 | `Poland Central`, `North Europe` or `Sweden Central` (low latency from Lithuania)   |
| Image                  | Ubuntu Server 24.04 LTS – x64 Gen2                                                 |
| Size                   | `Standard_B1s` (1 vCPU, 1 GiB); choose `Standard_B1ms` (2 GiB) if B1s is unavailable |
| Authentication type    | SSH public key; download the generated `.pem` key and keep it private              |
| Username               | `azureuser`                                                                        |
| Public inbound ports   | Allow selected ports → SSH (22)                                                    |

Keep the defaults on the other tabs, then select **Review + create** → **Create**. The default Standard public IP
address is static, so it will not change when the VM restarts.

Optional: on the VM's **Overview** page, select the public IP address → **Configuration** → **DNS name label**, for
example `paskutinis-game`. Players can then use `paskutinis-game.polandcentral.cloudapp.azure.com` instead of the IP.

## 3. Open the game port

On the VM page, open **Networking** → **Network settings** → **Create port rule** → **Inbound port rule**:

| Field                   | Value       |
| ----------------------- | ----------- |
| Destination port ranges | `8080`      |
| Protocol                | TCP         |
| Action                  | Allow       |
| Name                    | `game-8080` |

## 4. Install Docker

Connect from PowerShell (replace the key path and IP address):

```powershell
ssh -i $HOME\Downloads\game-server_key.pem azureuser@<VM_PUBLIC_IP>
```

On the VM:

```sh
sudo apt-get update
sudo apt-get install -y docker.io
sudo usermod -aG docker azureuser
exit
```

Connect again so the `docker` group membership applies.

## 5. Publish the server image and client

The [Release workflow](../.github/workflows/release.yaml) does this.

1. In GitHub, open the repository's **Settings** → **Secrets and variables** → **Actions** → **Variables** and
   create the repository variable `GAME_SERVER_ADDRESS` with value `ws://<VM_PUBLIC_IP_OR_DNS>:8080/game`.
   The Windows client opens with this address already filled in. Without the variable it defaults to
   `ws://localhost:8080/game`.
2. Create and push a version tag:

   ```powershell
   git tag v1.0.0
   ```

   ```powershell
   git push origin v1.0.0
   ```

3. Wait for the **Release** workflow in the **Actions** tab. It publishes:
   - `ghcr.io/titaliukas/paskutinis-atsiskaitymas-server:1.0.0` and `:latest` (AMD64 and ARM64);
   - a GitHub Release with `PaskutinisAtsiskaitymas-windows.zip` and the cross-platform `game-client.jar`.

To test a build without a Release, run the workflow from the **Actions** tab (**Run workflow**). It accepts a server
address for that run and uploads the client as a workflow artifact. Manual runs tag the image only `sha-<commit>`.

## 6. Run the server on the VM

GHCR packages start private. Either make the package public on GitHub (profile → **Packages** →
`paskutinis-atsiskaitymas-server` → **Package settings** → **Change visibility** → Public), or log in on the VM
with a personal access token that has only the `read:packages` scope:

```sh
docker login ghcr.io -u <github-username>
```

Start the server:

```sh
docker run -d --name game-server --restart unless-stopped --init \
  -p 8080:8080 ghcr.io/titaliukas/paskutinis-atsiskaitymas-server:latest
docker logs -f game-server
```

`--restart unless-stopped` starts the server again after a VM reboot. Press `Ctrl+C` to stop following logs.

From your own computer, check that the port is reachable:

```powershell
Test-NetConnection <VM_PUBLIC_IP> -Port 8080
```

`TcpTestSucceeded : True` means clients can connect.

## 7. Share the game

Send players the Release page link (`https://github.com/Titaliukas/Paskutinis-atsiskaitymas/releases/latest`).

- **Windows:** download `PaskutinisAtsiskaitymas-windows.zip`, extract it, and run
  `PaskutinisAtsiskaitymas\PaskutinisAtsiskaitymas.exe`. Java is bundled; nothing else needs to be installed.
  Windows SmartScreen may warn about an unsigned app: select **More info** → **Run anyway**.
- **macOS/Linux:** install Java 25 and run `java -jar game-client.jar ws://<VM_PUBLIC_IP_OR_DNS>:8080/game`.

The connection window shows the server address and nickname; each player changes the nickname before connecting.

## Updating the server

After pushing a new tag and waiting for the workflow:

```sh
docker pull ghcr.io/titaliukas/paskutinis-atsiskaitymas-server:latest
docker rm -f game-server
docker run -d --name game-server --restart unless-stopped --init \
  -p 8080:8080 ghcr.io/titaliukas/paskutinis-atsiskaitymas-server:latest
```

Removing the container closes all running lobbies. Update between play sessions.

## Saving credit

A running B1s VM costs roughly USD 8–10 per month. When nobody is playing, select **Stop** on the VM page; a
stopped (deallocated) VM only pays for its disk and public IP. **Start** it again before playing; the static IP and
the `--restart unless-stopped` container come back automatically. The VM's **Auto-shutdown** setting can stop it
every night.

## Troubleshooting

| Symptom                                       | Check                                                                                  |
| --------------------------------------------- | -------------------------------------------------------------------------------------- |
| `Test-NetConnection` fails                    | Port rule for TCP 8080 exists; VM is running; `docker ps` shows `game-server`          |
| `docker pull` says `unauthorized`             | Make the GHCR package public or run `docker login ghcr.io`                             |
| Client opens with `ws://localhost:8080/game`  | `GAME_SERVER_ADDRESS` was not set when the tag was built; set it and push a new tag, or edit the address in the window |
| Container exits immediately                   | `docker logs game-server`                                                              |
| `docker` needs `sudo`                         | Reconnect over SSH after `usermod -aG docker azureuser`                                |
