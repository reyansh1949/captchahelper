# CaptchaHelper (ek phone wala APK)

Accessibility Service jo `com.earn.money.online.cash.earning` app mein:
- Mega Quiz ka sawal hal karke sahi option dabati hai (math = calculator, baaki = app ki "Jawab list")
- "Collect Gem & Continue" dabati hai
- Ad mein "Close"/"Skip" ya corner icon dabati hai

"Claim a Gem - Watch Ad" jaise ad-launch buttons ko ye nahi dabati.

## APK banana (GitHub Actions)
Termux mein:
    termux-setup-storage
    pkg install -y git gh unzip
    cd ~ && unzip -o ~/storage/downloads/CaptchaHelper.zip
    cd CaptchaHelper
    gh auth login -h github.com -p https -s workflow -w
    git config --global user.email "me@example.com"
    git config --global user.name "me"
    git init -b main && git add . && git commit -m "CaptchaHelper"
    gh repo create quizhelper --private --source=. --push

Phir GitHub > repo > Actions mein build chalega (~5 min).
Khatam hone par repo > Releases > CaptchaHelper.apk download karke install karo.

## Chalu karna
1. App kholo > "Accessibility settings kholo" > Installed apps > CaptchaHelper > ON.
   (Android 13+: pehle Settings > Apps > CaptchaHelper > 3 dots > "Allow restricted settings".)
2. "Jawab list" mein `sawal | jawab` paste karke Save karo.
3. Mega Quiz kholo. Bas.
