// node --test tools/fortress-web/logic.test.mjs
import test from "node:test";
import assert from "node:assert/strict";
import { awwabPackages, blockers, currentOwner, dpmResult, parseAccounts, parseUsers, setOwnerCommand } from "./logic.js";

test("command names the pinned receiver", () => {
  assert.equal(setOwnerCommand("app.awwab"), "dpm set-device-owner app.awwab/app.awwab.protection.AwwabAdminReceiver");
});

test("finds release before debug", () => {
  assert.deepEqual(awwabPackages("package:app.awwab.debug\npackage:app.awwab\n"), ["app.awwab", "app.awwab.debug"]);
  assert.deepEqual(awwabPackages(""), []);
});

test("accounts: kinds and counts only, owner user only", () => {
  const out = `User UserInfo{0:Owner:c13} running:
  Accounts: 3
    Account {name=someone@gmail.com, type=com.google}
    Account {name=other@gmail.com, type=com.google}
    Account {name=WhatsApp, type=com.whatsapp}

User UserInfo{10:Work:30}:
  Accounts: 1
    Account {name=x, type=com.microsoft.workaccount}
`;
  assert.deepEqual(parseAccounts(out), [
    { type: "com.google", label: "جوجل", count: 2 },
    { type: "com.whatsapp", label: "واتساب", count: 1 },
  ]);
  assert.ok(!JSON.stringify(parseAccounts(out)).includes("gmail"));
  assert.deepEqual(parseAccounts("User UserInfo{0:Owner:4c13} running:\n  Accounts: 0\n"), []);
});

test("users: extra spaces are listed", () => {
  const u = parseUsers("Users:\n\tUserInfo{0:Owner:4c13} running\n\tUserInfo{95:DUAL_APP:20001010}\n");
  assert.equal(u.count, 2);
  assert.equal(u.extra[0].id, 95);
  assert.equal(parseUsers("Users:\n\tUserInfo{0:Owner:4c13} running\n").count, 1);
});

test("current owner", () => {
  assert.equal(currentOwner("  Device Owner: \n    admin=ComponentInfo{app.awwab/app.awwab.protection.AwwabAdminReceiver}\n"), "app.awwab");
  assert.equal(currentOwner("  Device Owner Type: -1\n    Has PO:\n"), null);
});

test("dpm results seen on real devices map to advice", () => {
  assert.equal(dpmResult("Success: Device owner set to package app.awwab/...").kind, "ok");
  assert.equal(dpmResult("java.lang.IllegalStateException: Not allowed to set the device owner because there are already some accounts on the device.").kind, "accounts");
  assert.equal(dpmResult("java.lang.IllegalStateException: Not allowed to set the device owner because there are already several users on the device.").kind, "users");
  assert.equal(dpmResult("java.lang.SecurityException: Neither user 2000 nor current process has android.permission.MANAGE_DEVICE_ADMINS.").kind, "xiaomi");
  assert.equal(dpmResult("java.lang.IllegalArgumentException: Unknown admin: ComponentInfo{app.awwab/...}").kind, "notInstalled");
  assert.equal(dpmResult("something new").kind, "unknown");
});

test("blockers", () => {
  const ok = { packages: ["app.awwab"], accounts: [], users: { count: 1 }, owner: null };
  assert.deepEqual(blockers(ok), []);
  assert.deepEqual(blockers({ ...ok, owner: "app.awwab" }), []);
  assert.deepEqual(blockers({ ...ok, owner: "com.other" }), ["owner"]);
  assert.deepEqual(blockers({ ...ok, accounts: [{}], users: { count: 2 } }), ["users", "accounts"]);
});
