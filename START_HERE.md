# Start here: run Ship Risk Radar on your computer

This guide is for you if you have never done this before. You do not need to know programming, and you do not need to write any code.

**What you get:** a website on your own computer. It shows ships on a map, gives each one a risk score, and says why.

**What you do:**

1. Install one free program, called Docker.
2. Download this project.
3. Double-click one file.

The first time takes a while, because your computer downloads a lot. Afterwards, starting takes about a minute.

---

## Before you begin

You need:

- **Windows 10 or 11** (64-bit) with the latest updates. For a Mac, see [On a Mac](#on-a-mac).
- **8 GB of memory (RAM)** or more.
- **10 GB of free disk space** or more, plus some for Docker itself.
- **Internet**, at least for the first start.

You do **not** need an account, a password or a payment card.

---

## Step 1: Install Docker Desktop

Docker is a free program for personal use. It runs all parts of this project for you, so you do not have to install them one by one.

1. Open <https://www.docker.com/products/docker-desktop/>.
2. Download the version for Windows. Most computers need **AMD64**, also when they have an Intel processor.
3. Open the downloaded file, **Docker Desktop Installer.exe**.
4. Keep the settings that it suggests, and click through to the end.
5. Restart your computer if it asks you to.
6. Open **Docker Desktop** from the Windows Start menu.
7. Accept the terms. If it asks you to sign in, you can skip that.
8. Wait until it says **Engine running** at the bottom left.

**Leave Docker Desktop open.** The project works only while Docker is running.

---

## Step 2: Download the project

1. Open <https://github.com/wolf671/Ship-radar>.
2. Click the green button **Code**.
3. Click **Download ZIP**.
4. Open your **Downloads** folder and find **Ship-radar-main.zip**.
5. **Right-click** it, choose **Extract All**, then **Extract**.

> **Important:** do not skip "Extract All". The project does not work from inside the ZIP file.

Now open the new folder **Ship-radar-main**. If you see another folder with the same name in it, open that one too. You are in the right place
when you see files such as **start.bat** and **README.md**.

---

## Step 3: Start it

1. Make sure that Docker Desktop is open and says **Engine running**.
2. Double-click **start.bat**. (Windows may show it as just **start**, with a small gear icon.)
3. If Windows shows a blue box "Windows protected your PC", click **More info**, then **Run anyway**. Windows shows this for files from the
   internet that it does not know. Do this only if you downloaded the project from the address in step 2.
4. A window with moving text opens. This is normal. **Do not close it.**
5. Wait. The first time it took 5 minutes on a fast connection. On a slow one it can take much longer.
6. When it is ready, the window says **all healthy**, and your browser opens the map.

If the browser does not open by itself, open it and go to **<http://localhost:4200>**.

> "localhost" means "this computer". The website runs only for you. Nobody else can see it.

**You did it!** The black window closes by itself. The website keeps running.

---

## Step 4: Look around

The menu is at the top. If you do not see these words, click the button with three lines (☰) at the top left.

| Click | What you see |
|---|---|
| **Live map** | The ships. Click a ship to see its score, the reason and its arrival time |
| **Fleet** | A list of all ships |
| **Ports** | How busy each port is |
| **Insights** | Charts, for example which ports expect late ships |
| **Ask** | Click a ready-made question, such as "Which ships are predicted to arrive late?" |
| **The bell** at the top right | Ships with a high risk |

**What the colours mean:** green is LOW risk, orange is MEDIUM and red is HIGH.

**Are these ships real?** Not at first. Ships whose name starts with **SIM** are made up, and the label **DEMO** at the top says so. The next step
shows how to see real ships.

---

## Step 5 (optional): Try the other two modes

For these, you type a short command.

1. Open the project folder, the one with **start.bat**.
2. Click once in the **address bar** at the top of the folder window, where the folder's path is.
3. Type `cmd` and press **Enter**. A black window opens.
4. Type one of these commands and press **Enter**:

**A short story, best for showing to others.** After about one minute a ship gets into trouble and turns red. After about three minutes a queue forms at
a port, and after about five minutes a cyclone appears. It works without internet, but only after you did step 3 once.

```
start.bat --offline
```

**Real ships**, live from the sea around Finland. This needs internet. Wait a few minutes for the ships to come in.

```
start.bat --live
```

To go back to the normal mode, double-click **start.bat** again.

---

## Stop it, and start it again

| I want to | Do this |
|---|---|
| **Stop** the project | Double-click **stop.bat**. Your data stays |
| **Start** it again | Open Docker Desktop, then double-click **start.bat** |
| **Delete all data** and begin fresh | Double-click **reset.bat**, type `y` and press Enter |
| **Remove** everything | Double-click **stop.bat**, delete the project folder, then uninstall Docker Desktop in the Windows settings |

---

## If something goes wrong

The black window says what is wrong, in red, after the word **ERROR**. Find it here:

| Message or problem | What to do |
|---|---|
| **Docker is not installed** | Do step 1. If you just did, restart your computer |
| **Docker is not running**, or **did not start within 90 seconds** | Open Docker Desktop, wait for **Engine running**, then double-click **start.bat** again |
| Docker says something about **WSL** | Click the Start menu, type `PowerShell`, right-click it and choose **Run as administrator**. Type `wsl --update`, press Enter, then restart your computer |
| Docker says something about **virtualization** | It is switched off in your computer. Follow [Docker's help page](https://docs.docker.com/desktop/troubleshoot-and-support/troubleshoot/topics/), or ask somebody who knows computers |
| **Port 4200 is already used** (or 8080, 8000, 5433) | Another program uses the same "door". The message names it. Close that program, or restart your computer, then try again |
| **Only … GB are free** | Delete files that you do not need, then try again |
| **A download failed** | Check your internet, then double-click **start.bat** again. It continues with what it already has |
| **Not healthy** | Double-click **stop.bat**, then **start.bat**. If it happens again, ask for help as described below |
| The window says it cannot find a file or path | You are probably still inside the ZIP. Do "Extract All" in step 2 |
| The website does not open | Check that Docker Desktop is open. Then go to <http://localhost:4200> |
| The map has no ships | Wait one minute, then press **F5** |

**Still stuck?** Open the folder **logs** in the project folder. Send the newest file to the person who gave you this project, with a photo of the
black window.

---

## On a Mac

These steps have not been tested on a real Mac yet.

1. Install [Docker Desktop for Mac](https://docs.docker.com/desktop/setup/install/mac-install/). Choose **Apple silicon** for M1 and newer, or **Intel chip**
   for older Macs. Open it, and wait until it is running.
2. Download the ZIP as in step 2, and double-click it to unpack it.
3. Open the program **Terminal**.
4. Type `cd` and a space. Drag the project folder into the Terminal window, then press **Enter**.
5. Type this and press **Enter**:

```
bash start.sh
```

To stop, type `bash stop.sh` in the same way.

---

## Good to know

- **This is a demo.** Do not use it to steer a ship or to make real business decisions.
- **You cannot break anything.** If something looks strange, double-click **reset.bat** and begin fresh.
- **Do you want to know more?** The [README](README.md) explains how the project works.
