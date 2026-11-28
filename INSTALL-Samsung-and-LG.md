# TV Bible Screensaver — Samsung & LG install guide

Samsung and LG TVs don't run Android apps, so these are separate web editions of the same app. They have the same window scene, the four seasons, handwritten verses in two languages, weather, clock and the chapter QR code.

**One difference:** Samsung and LG don't let outside apps replace the TV's own screensaver. On these TVs you open TV Bible Screensaver like any other app and leave it running. It keeps the screen awake by itself.

Both TVs only accept apps from their official stores. Until the app is published there, you install it in **Developer Mode** using a computer on the same Wi-Fi as the TV.

---

## Samsung (Tizen) — `TV-Bible-Screensaver-Samsung-Tizen-v1.0.wgt`

1. **Turn on Developer Mode on the TV**
   1. Open **Apps**.
   2. On the remote, press **1 2 3 4 5**.
   3. Switch Developer mode **On**.
   4. Enter your computer's IP address.
   5. Restart the TV.
2. **Install Tizen Studio on the computer.** It is free from developer.samsung.com. In its Package Manager, add **TV Extensions** and **Samsung Certificate Extension**.
3. **Create a certificate.** In Tizen Studio open **Tools → Certificate Manager → + → Samsung**. Sign in with a free Samsung account. When asked, add the TV's DUID; the Device Manager shows it once the TV is connected.
4. **Connect to the TV.** In **Device Manager**, choose **Remote Device Manager → +** and enter the TV's IP address. Turn the connection on.
5. **Sign and install.** Run these commands on the computer:
   ```
   tizen package -t wgt -s <your-certificate-profile> -- TV-Bible-Screensaver-Samsung-Tizen-v1.0.wgt
   tizen install -n TV-Bible-Screensaver-Samsung-Tizen-v1.0.wgt -t <tv-name>
   ```
6. The app appears in **Apps** as **TV Bible Screensaver**.

## LG (webOS) — `TV-Bible-Screensaver-LG-webOS-v1.0.ipk`

1. **Install the Developer Mode app on the TV.** In the LG Content Store, install **Developer Mode** and sign in with a free LG developer account from webostv.developer.lge.com.
2. **Turn it on.** Switch on **Dev Mode Status** and **Key Server**. The TV restarts.
3. **Install the webOS CLI on the computer:**
   ```
   npm install -g @webos-tools/cli
   ```
4. **Connect and install:**
   ```
   ares-setup-device        (add the TV: its IP address, port 9922, user prisoner)
   ares-novacom --device tv --getkey     (enter the passphrase shown in the TV's Developer Mode app)
   ares-install --device tv TV-Bible-Screensaver-LG-webOS-v1.0.ipk
   ```
5. The app appears in the TV's launcher.

**Note:** LG Developer Mode expires after 50 hours unless you press **Extend** in the Developer Mode app.

---

## Using it (both TVs)

| Remote | Action |
|---|---|
| ◀ / ▶ | Previous / next verse |
| OK | Settings |
| ▲ ▼ in Settings | Move between rows |
| ◀ ▶ in Settings | Change the selected value |
| Back | Close Settings, or exit the app |

**Settings:**
- Season theme (Automatic by date, or Spring, Summer, Fall, Winter, Classic)
- First and second language (12 languages)
- How often the verse changes
- Chapter QR code
- Evening light
- °C / °F
- 12/24-hour clock
- Soft music
- Weather location

## Any other TV or screen

`TV-Bible-Screensaver-Web-v1.0.zip` runs in any browser. Unzip it and open `index.html`. Use it on a PC on the TV, a Raspberry Pi, a digital signage player, or a TV browser.

© VELTHON Design & Development
