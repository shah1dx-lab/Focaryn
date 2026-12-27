// The only JavaScript in Focaryn. It runs inside a hidden WebView that has network loads blocked.
// Kotlin passes in the chain info (pinned in the app) and, for decrypting, the beacon of the round
// (fetched by Kotlin from the drand relays). So this file never needs the network.
//
// Calls from Kotlin:  FocarynTlock.encrypt(id, infoJson, round, plaintext)
//                     FocarynTlock.decrypt(id, infoJson, armoredText, beaconJson)
//                     FocarynTlock.selfTest(id, infoJson)
// Every call answers through FocarynBridge.done(id, ok, text), which Kotlin provides.
import { timelockEncrypt, timelockDecrypt } from "tlock-js";
import { Buffer } from "buffer";

// A stand-in for tlock-js's ChainClient that never touches the network.
function clientFor(info, beacon) {
  const chain = { baseUrl: "offline", info: async () => info };
  return {
    options: { disableBeaconVerification: true, noCache: true },
    chain: () => chain,
    latest: async () => {
      if (!beacon) throw new Error("no beacon");
      return beacon;
    },
    get: async (round) => {
      if (beacon && Number(beacon.round) === Number(round)) return beacon;
      throw new Error("no beacon for round " + round);
    },
  };
}

function run(id, fn) {
  Promise.resolve()
    .then(fn)
    .then(
      (text) => window.FocarynBridge.done(id, true, String(text)),
      (err) => window.FocarynBridge.done(id, false, String(err && err.message ? err.message : err)),
    );
}

window.FocarynTlock = {
  encrypt(id, infoJson, round, plaintext) {
    run(id, async () => {
      const client = clientFor(JSON.parse(infoJson), null);
      return await timelockEncrypt(Number(round), Buffer.from(plaintext, "utf8"), client);
    });
  },
  decrypt(id, infoJson, armored, beaconJson) {
    run(id, async () => {
      const client = clientFor(JSON.parse(infoJson), JSON.parse(beaconJson));
      const out = await timelockDecrypt(armored, client);
      return typeof out === "string" ? out : Buffer.from(out).toString("utf8");
    });
  },
  selfTest(id, infoJson) {
    run(id, async () => {
      const client = clientFor(JSON.parse(infoJson), null);
      const text = await timelockEncrypt(100000000, Buffer.from("focaryn-selftest", "utf8"), client);
      if (String(text).indexOf("-----BEGIN AGE ENCRYPTED FILE-----") !== 0) throw new Error("unexpected output");
      return "ok";
    });
  },
};

if (window.FocarynBridge && window.FocarynBridge.ready) window.FocarynBridge.ready();
