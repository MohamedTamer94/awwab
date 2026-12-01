// Pure logic for the Fortress setup page: read what the phone says, decide what to show.
// No browser APIs here, so it can be tested with `node --test tools/fortress-web/logic.test.mjs`.

export const ADMIN_CLASS = "app.awwab.protection.AwwabAdminReceiver";
export const RELEASE_PKG = "app.awwab";
export const DEBUG_PKG = "app.awwab.debug";

export function setOwnerCommand(pkg) {
  return `dpm set-device-owner ${pkg}/${ADMIN_CLASS}`;
}

/** Which Awwab builds are installed, from `pm list packages app.awwab`. Release first. */
export function awwabPackages(pmOutput) {
  const found = new Set(
    pmOutput.split("\n").map((l) => l.trim().replace(/^package:/, "")).filter(Boolean),
  );
  return [RELEASE_PKG, DEBUG_PKG].filter((p) => found.has(p));
}

/** Known account types, shown by kind only. Names and emails are never read into the page. */
const ACCOUNT_LABELS = [
  [/^com\.google$/, "جوجل"],
  [/^com\.whatsapp(\.w4b)?$/, "واتساب"],
  [/^org\.telegram/, "تيليجرام"],
  [/^org\.thoughtcrime\.securesms$/, "سيجنال"],
  [/^com\.osp\.app\.signin$/, "حساب سامسونج"],
  [/^com\.xiaomi$/, "حساب شاومي (Mi)"],
  [/^com\.(hihonor\.id|huawei\.hwid)/, "حساب هونر/هواوي"],
  [/^com\.microsoft|^com\.azure/, "مايكروسوفت"],
  [/^com\.facebook/, "فيسبوك/ماسنجر"],
  [/^com\.viber/, "فايبر"],
  [/^com\.skype/, "سكايب"],
  [/^com\.truecaller/, "تروكولر"],
];

export function accountLabel(type) {
  for (const [re, label] of ACCOUNT_LABELS) if (re.test(type)) return label;
  return type;
}

/**
 * Account kinds and counts from `dumpsys account`, for the main user only.
 * Returns [{ type, label, count }]. Only the `type=` part of each line is kept.
 */
export function parseAccounts(dumpsys) {
  // Sections start with "User UserInfo{0:..." on most versions; keep the first (owner) section.
  const sections = dumpsys.split(/\n(?=User UserInfo\{)/);
  const owner = sections.find((s) => /User UserInfo\{0:/.test(s)) ?? sections[0] ?? "";
  const counts = new Map();
  for (const m of owner.matchAll(/Account \{name=.*?, type=([^}\s]+)\}/g)) {
    counts.set(m[1], (counts.get(m[1]) ?? 0) + 1);
  }
  return [...counts].map(([type, count]) => ({ type, label: accountLabel(type), count }));
}

/** Users and profiles from `pm list users`: the owner plus anything else (work profile, clone, private space…). */
export function parseUsers(pmUsers) {
  const users = [...pmUsers.matchAll(/UserInfo\{(\d+):([^:}]*):/g)].map((m) => ({ id: Number(m[1]), name: m[2] }));
  return { count: users.length, extra: users.filter((u) => u.id !== 0) };
}

/** The current device owner's package from `dumpsys device_policy`, or null. */
export function currentOwner(dumpsys) {
  const m = dumpsys.match(/Device Owner:\s*\n\s*admin=ComponentInfo\{([^/}]+)\//);
  return m ? m[1] : null;
}

/**
 * What the result of `dpm set-device-owner` means. kind:
 *  ok, accounts, users, owner, xiaomi, notInstalled, provisioned, unknown
 */
export function dpmResult(output) {
  const o = output;
  if (/^Success/m.test(o)) return { kind: "ok" };
  if (/already some accounts/i.test(o)) return { kind: "accounts" };
  if (/several users|multiple users|already .*users/i.test(o)) return { kind: "users" };
  if (/already (has a|set the) device owner|device owner is already set|already a device owner/i.test(o)) return { kind: "owner" };
  if (/MANAGE_DEVICE_ADMINS|MANAGE_PROFILE_AND_DEVICE_OWNERS/.test(o)) return { kind: "xiaomi" };
  if (/Unknown admin|not installed|Bad admin/i.test(o)) return { kind: "notInstalled" };
  if (/already been provisioned|already provisioned/i.test(o)) return { kind: "provisioned" };
  return { kind: "unknown" };
}

/** Everything the "run" button needs to be safe to press. Returns the list of blockers (empty = ready). */
export function blockers({ packages, accounts, users, owner }) {
  const b = [];
  if (packages.length === 0) b.push("notInstalled");
  if (owner && !packages.includes(owner)) b.push("owner");
  if (users.count > 1) b.push("users");
  if (accounts.length > 0) b.push("accounts");
  return b;
}
