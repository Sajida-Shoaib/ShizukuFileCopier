# PIKAZOO PROJECT 4.7 - Guide

Shizuku supported. Ye guide teeno zips (GLOBAL, KOREA, FLASH) ke liye same hai.

## 1. App info

| Cheez | Value |
|---|---|
| App name (launcher mein) | PikazooProject |
| applicationId | `com.pikazoo.project` |
| Version | 4.7 (versionCode 47) |
| Min Android | 8.0 (API 26) |
| File access | Shizuku se (storage permission nahi lagti) |

`applicationId` mein kam se kam ek dot chahiye hota hai, isliye sirf `PikazooProject` nahi likh sakte. Naam launcher mein `PikazooProject` hi dikhta hai.

## 2. Screen (3 controls)

1. **Dropdown (sabse upar):** GLOBAL / KOREA / FLASH. Jo chuno, dono buttons usi ke paths use karte hain. Job chalte waqt dropdown band rehta hai.
2. **Add 4.7 Resources:** `resources.zip` extract hoti hai aur sab kuch selected version ke `Saved` folder mein jata hai. Progress bar 1% se 100% tak chalta hai.
3. **Apply Smoother:** `sav.zip` extract hoti hai aur sab kuch selected version ke `SaveGames` folder mein jata hai. Isme progress bar nahi hai, sirf neeche status text aata hai.

## 3. Paths

Base: `/storage/emulated/0/Android/data/<package>/files/UE4Game/ShadowTrackerExtra/ShadowTrackerExtra/Saved`

| Version | Package | Add 4.7 Resources -> | Apply Smoother -> |
|---|---|---|---|
| GLOBAL | `com.tencent.ig` | `<base>` | `<base>/SaveGames` |
| KOREA | `com.pubg.krmobile` | `<base>` | `<base>/SaveGames` |
| FLASH | `com.tencent.igfit` | `<base>` | `<base>/SaveGames` |

Ye saari values sirf `app/src/main/java/com/pikazoo/project/GameConfig.kt` mein hain. Kuch badalna ho to wahin badlo.

## 4. Assets (zaroori files)

Dono zip `app/src/main/assets/` mein jaati hain, bilkul ye naam, chhote letters:

| File | Kis button ke liye |
|---|---|
| `resources.zip` | Add 4.7 Resources |
| `sav.zip` | Apply Smoother |

- Zip ke andar jo folder structure hai wahi as-is extract hota hai.
- Jo file pehle se maujood hai wo overwrite hoti hai.
- Zip normal format ki honi chahiye (Deflate ya Store). MT Manager ya 7-Zip se bani zip theek hai.
- Zip ke andar `..` wale ya bahar nikalne wale paths skip ho jaate hain (safety).
- Har file pehle `.pz_tmp` naam se likhi jati hai, phir rename hoti hai, taaki beech mein ruk jaye to adhi-likhi file na bache.

## 5. Teen zips ka matlab

Teeno zips ka code bilkul same hai. Fark sirf `VARIANT.txt` mein hai: usme GLOBAL, KOREA ya FLASH likha hai, aur app khulte hi dropdown wahi version dikhata hai. Baad mein user teeno mein se kuch bhi chun sakta hai. Tujhe ek hi app chahiye to koi bhi ek zip le lo.

## 6. GitHub Actions se APK banana

1. Repo mein `.github/workflows/build.yml` file banao aur diya hua `build.yml` ka content usme paste karo.
2. Zip ka naam `project.zip` karo aur repo ke root mein upload karo. Workflow khud unpack karke build chalata hai.
3. `resources.zip` aur `sav.zip` ko `app/src/main/assets/` mein daalo. Workflow `project.zip` unpack karte waqt purani assets bacha ke rakhta hai, to ye ek baar daalna kaafi hai.
4. Actions tab kholo, `Build APK` run ke end mein **Artifacts** se `PIKAZOO-PROJECT-<VARIANT>-4.7-debug-apk` download karo.

Dhyan do:
- GitHub website se upload par ek file ki limit 25 MB hai. Git push se 100 MB per file. Badi zip ho to git se push karo.
- APK debug key se sign hoti hai. GitHub har run par nayi debug key banata hai, to nayi build install karne se pehle purani PikazooProject uninstall karo.
- Assets na ho to build phir bhi banta hai (Actions mein warning aati hai), par us button par app error dikhayega.

## 7. Start screen (permission gate)

App khulte hi pehle **Setup required** screen aati hai. Main screen tab tak nahi khulti jab tak ye chaaron ✓ na ho jayein:

1. Shizuku is running
2. Shizuku access for this app
3. Storage access (Android 11+ par "All files access", us se purane par read/write)
4. Notifications

Neeche ek hi button hota hai jo pehli missing cheez ke liye kaam karta hai. Settings se wapas aate hi screen khud re-check karti hai.

## 7. Shizuku setup (phone par)

1. Shizuku app install karo aur start karo (Wireless debugging ya root se).
2. PikazooProject kholo. Upar `Shizuku: running` (green) dikhna chahiye.
3. Koi button dabao. Pehli baar Shizuku permission puchega, **Allow** karo.
4. Game ko kam se kam ek baar open kar chuke ho (warna game ka data folder nahi hota aur app error deti hai).

## 8. Use karne ka tareeka

1. Game band karo.
2. Dropdown se version chuno.
3. `Add 4.7 Resources` dabao, 100% hone do. Phir `Apply Smoother` dabao.
4. Extract chalte waqt app band mat karo, aur back dabane par "Please wait" aayega.

## 9. Errors

| Message | Matlab / kya karna hai |
|---|---|
| Shizuku is not running | Shizuku app kholke start karo |
| Shizuku permission was denied | Shizuku app mein PikazooProject ko Allow karo |
| `<file>` is not inside the app | assets mein zip nahi thi, daal ke dobara build karo |
| Game folder not found | Game install karke ek baar open karo, ya galat version chuna hai |
| Failed ... N failed | Neeche status mein pehli galtiyan likhi hoti hain, wahi bhejo |
| Waiting for the Shizuku permission ... (60 sec baad error) | Popup nahi aaya. Shizuku app > Authorized apps mein PikazooProject ko Allow karo |
| The Shizuku service did not start within 20 seconds | Shizuku ko stop karke dobara start karo, phir button dabao |
| The Shizuku service connected but never answered | Same: Shizuku restart karo, phir try karo |
| No progress for 45 seconds | Storage full ya phone slow, free space check karke dobara try karo |
| Timeout ke neeche `--- Diagnostics ---` | Us poore text ko long-press karke copy karo (ya screenshot lo) aur bhejo. `Service log` se pata chalta hai service kahan tak chali |

## 10. Pehli baar device par ye check karo

Ye code mere paas compile ya run nahi hua, isliye ye 4 cheezein phone par dekhni hain:

- Build pass hota hai ya nahi (Actions log).
- Shizuku permission dialog aata hai aur `Shizuku: running` green hota hai.
- Extract hui files game ke folder mein sahi jagah dikhti hain, aur game unhe padh leta hai.
- Progress bar 1% se 100% tak jata hai aur end par "Done. N files" aata hai.

## 11. Project files

| File | Kaam |
|---|---|
| `GameConfig.kt` | Version, package names, paths, zip ke naam |
| `MainActivity.kt` | Screen, Shizuku permission, job start |
| `FileService.kt` | Shizuku process ke andar extraction |
| `IFileService.aidl`, `IProgressCallback.aidl` | App aur Shizuku process ke beech ka rasta |
| `HeaderLineView.kt`, `FancyProgressView.kt` | Rainbow line aur animated progress bar |
| `PermissionGateActivity.kt`, `Permissions.kt`, `activity_gate.xml` | Start screen jo permissions check karti hai |
| `VARIANT.txt` | Dropdown ka default version |
