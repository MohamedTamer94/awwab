// The Fortress setup page: connect over WebUSB, check the phone, run one command. See logic.js for the rules.
import { awwabPackages, blockers, currentOwner, dpmResult, parseAccounts, parseUsers, setOwnerCommand } from "./logic.js";

const $ = (id) => document.getElementById(id);
const demo = new URLSearchParams(location.search).has("demo");
let adb = null; // { shell(cmd): Promise<string>, close() }
let pkg = null;

function show(step) {
  for (const s of document.querySelectorAll(".step")) s.classList.toggle("on", s.id === step);
}

function message(el, text, cls = "muted") {
  el.hidden = !text;
  el.className = cls;
  el.textContent = text ?? "";
}

// ---- Connecting ----

async function connectUsb() {
  const { Adb, AdbDaemonTransport, AdbDaemonWebUsbDeviceManager, AdbWebCredentialStore } = await import("./adb.bundle.js");
  const manager = AdbDaemonWebUsbDeviceManager.BROWSER;
  const device = await manager.requestDevice();
  if (!device) throw Object.assign(new Error("cancelled"), { kind: "cancelled" });
  let connection;
  try {
    connection = await device.connect();
  } catch (e) {
    throw Object.assign(e, { kind: "busy" });
  }
  const transport = await AdbDaemonTransport.authenticate({
    serial: device.serial,
    connection,
    credentialStore: new AdbWebCredentialStore("Awwab Fortress"),
  });
  const client = new Adb(transport);
  return {
    shell: (cmd) => client.subprocess.noneProtocol.spawnWaitText(cmd),
    close: () => client.close(),
  };
}

/** A pretend phone for trying the page without a cable (?demo). Accounts disappear on the second check. */
function demoPhone() {
  let checks = 0;
  return {
    async shell(cmd) {
      await new Promise((r) => setTimeout(r, 300));
      if (cmd.startsWith("getprop ro.product.manufacturer")) return "HONOR\n";
      if (cmd.startsWith("getprop ro.product.model")) return "Demo phone\n";
      if (cmd.startsWith("getprop ro.build.version.release")) return "14\n";
      if (cmd.startsWith("pm list packages")) return "package:app.awwab\n";
      if (cmd.startsWith("pm list users")) return "Users:\n\tUserInfo{0:Owner:c13} running\n";
      if (cmd.startsWith("dumpsys device_policy")) return "  Device Owner Type: -1\n";
      if (cmd.startsWith("dumpsys account")) {
        checks++;
        return checks < 2
          ? "User UserInfo{0:Owner:c13} running:\n  Accounts: 2\n    Account {name=a, type=com.google}\n    Account {name=b, type=com.whatsapp}\n"
          : "User UserInfo{0:Owner:c13} running:\n  Accounts: 0\n";
      }
      if (cmd.startsWith("dpm set-device-owner")) return "Success: Device owner set to package app.awwab/app.awwab.protection.AwwabAdminReceiver\n";
      return "";
    },
    close() {},
  };
}

$("b-connect").addEventListener("click", async () => {
  const msg = $("connect-msg");
  message(msg, "على الهاتف: الموافقة على «السماح بتصحيح USB؟» (مع «السماح دائمًا من هذا الحاسوب»).");
  $("b-connect").disabled = true;
  try {
    adb = demo ? demoPhone() : await connectUsb();
    show("s-check");
    await check();
  } catch (e) {
    console.error(e);
    const text = {
      cancelled: "لم يُختَر هاتف. إن لم يظهر الهاتف في القائمة: التأكد من الكابل، ومن تفعيل «تصحيح USB»، ثم المحاولة مرة أخرى.",
      busy: "الهاتف مشغول ببرنامج آخر على هذا الحاسوب (غالبًا adb أو Android Studio). إغلاقه، ثم فصل الكابل ووصله، ثم المحاولة مرة أخرى. على ويندوز قد يلزم تعريف USB من الشركة المصنّعة.",
    }[e.kind] ?? "تعذّر الاتصال. فصل الكابل ووصله، وفتح قفل الهاتف، والموافقة على رسالة التصحيح، ثم المحاولة مرة أخرى.";
    message(msg, text, "error");
  } finally {
    $("b-connect").disabled = false;
  }
});

// ---- Checking ----

function item(ok, text, extra) {
  const li = document.createElement("li");
  const dot = document.createElement("span");
  dot.className = `dot ${ok === null ? "wait" : ok ? "ok" : "bad"}`;
  dot.textContent = ok === null ? "…" : ok ? "✓" : "!";
  const body = document.createElement("div");
  body.textContent = text;
  if (extra) {
    const small = document.createElement("div");
    small.className = "muted";
    small.textContent = extra;
    body.append(small);
  }
  li.append(dot, body);
  return li;
}

async function check() {
  const list = $("checks");
  list.replaceChildren(item(null, "جارٍ الفحص…"));
  $("b-run").disabled = true;
  message($("run-msg"), "");
  const sh = (c) => adb.shell(c);
  const [maker, model, release, pmOut, usersOut, policyOut, accountsOut] = await Promise.all([
    sh("getprop ro.product.manufacturer"), sh("getprop ro.product.model"), sh("getprop ro.build.version.release"),
    sh("pm list packages app.awwab"), sh("pm list users"), sh("dumpsys device_policy"), sh("dumpsys account"),
  ]);
  $("device-line").textContent = `${maker.trim()} ${model.trim()} — أندرويد ${release.trim()}`;
  const packages = awwabPackages(pmOut);
  pkg = packages[0] ?? null;
  const accounts = parseAccounts(accountsOut);
  const users = parseUsers(usersOut);
  const owner = currentOwner(policyOut);
  const blocks = blockers({ packages, accounts, users, owner });

  if (owner && packages.includes(owner)) {
    show("s-done");
    return;
  }
  list.replaceChildren(
    item(packages.length > 0, "أوّاب مثبّت", packages.length > 1 ? "توجد نسختان؛ ستُستعمَل النسخة العادية (app.awwab)." : packages.length === 0 ? "ثبّت أوّاب أولًا (آخر إصدار)." : null),
    item(!blocks.includes("owner"), "لا يوجد «مالك جهاز» آخر", blocks.includes("owner") ? `يوجد تطبيق آخر يملك الجهاز (${owner}). لا يمكن وجود مالكَين.` : null),
    item(users.count <= 1, "لا مساحات أخرى على الهاتف", users.count > 1 ? `عددها: ${users.extra.length}` : null),
    item(accounts.length === 0, "لا حسابات على الهاتف",
      accounts.length ? accounts.map((a) => (a.count > 1 ? `${a.label} ×${a.count}` : a.label)).join("، ") : null),
  );
  $("accounts-help").hidden = !blocks.includes("accounts");
  $("users-help").hidden = !blocks.includes("users");
  $("b-run").disabled = blocks.length > 0;
}

$("b-recheck").addEventListener("click", () => check().catch(lost));

function lost(e) {
  console.error(e);
  show("s-start");
  message($("connect-msg"), "انقطع الاتصال بالهاتف. وصله مرة أخرى ثم «اتصال بالهاتف».", "error");
}

// ---- Running ----

const advice = {
  accounts: "ما زال على الهاتف حساب. إن كان الهاتف قد أُعيد تشغيله للتو، فهذه رسالة مؤقتة أحيانًا: إعادة المحاولة بعد دقيقة.",
  users: "على الهاتف مساحة أخرى (تطبيقات مزدوجة، مساحة خاصة، مجلد آمن…). تُحذف ثم يُعاد الفحص.",
  owner: "يوجد «مالك جهاز» آخر على الهاتف. لا يمكن تفعيل الحصن معه.",
  xiaomi: "شاومي: يلزم تفعيل «تصحيح USB (إعدادات الأمان)» في خيارات المطوّر، ثم المحاولة مرة أخرى.",
  notInstalled: "أوّاب غير مثبّت، أو إصداره قديم لا يعرف الحصن. تحديثه ثم المحاولة مرة أخرى.",
  provisioned: "هذا الهاتف يرفض «مالك الجهاز» بعد الإعداد الأول. هذه حالة نادرة؛ يُرجى إبلاغنا بنوع الهاتف.",
  unknown: "لم ينجح الأمر. هذا ما قاله الهاتف:",
};

$("b-run").addEventListener("click", async () => {
  if (!pkg) return;
  const msg = $("run-msg");
  $("b-run").disabled = true;
  message(msg, "جارٍ التفعيل…");
  try {
    // Right after a boot, Android can briefly claim there are accounts when there are none: retry for a minute.
    let out = "", r;
    for (let i = 0; i < 6; i++) {
      out = await adb.shell(setOwnerCommand(pkg));
      r = dpmResult(out);
      if (r.kind !== "accounts") break;
      message(msg, "الهاتف يقول إن عليه حسابًا… إعادة المحاولة تلقائيًا (قد تستغرق دقيقة).");
      await new Promise((res) => setTimeout(res, 10_000));
      if (parseAccounts(await adb.shell("dumpsys account")).length > 0) break;
    }
    if (r.kind === "ok") {
      show("s-done");
      adb.close();
      return;
    }
    message(msg, advice[r.kind], "error");
    if (r.kind === "unknown") {
      const pre = document.createElement("pre");
      pre.textContent = out.split("\n").filter((l) => !/^\s+at /.test(l)).slice(0, 4).join("\n");
      msg.append(pre);
    }
    $("b-run").disabled = false;
  } catch (e) {
    lost(e);
  }
});

if (!demo && !("usb" in navigator)) {
  $("no-usb").hidden = false;
  $("b-connect").disabled = true;
}
