// Same two protocols as JsonCodec.java / TextCodec.java, for the browser.
// Used by the phone app (Member 4) and the dashboard (Lina).
(function () {
  const KEYS = ["type", "id", "seq", "from", "to", "ts", "body"];

  // Must match MessageType.java on the Java server.
  const TYPES = [
    "REGISTER",
    "LOGIN",
    "AUTH_OK",
    "AUTH_FAIL",
    "MSG",
    "ACK",
    "SYNC",
    "HISTORY_END",
    "USERS",
    "GROUP_CREATE",
    "GROUP_INFO",
    "PING",
    "PONG",
    "ERROR",
    "DELIVERED",
    "READ"
  ];

  const HEADERS = ["id", "seq", "from", "to", "ts", "len"];

  function checkType(t) {
    if (!TYPES.includes(t)) {
      throw new Error("unknown type: " + t);
    }
  }

  const json = {
    name: "json",

    encode(msg) {
      checkType(msg.type);

      // Build in fixed key order so the output matches the Java side.
      return JSON.stringify({
        type: msg.type,
        id: msg.id,
        seq: msg.seq,
        from: msg.from,
        to: msg.to,
        ts: msg.ts,
        body: msg.body
      });
    },

    decode(str) {
      let o;

      try {
        o = JSON.parse(str);
      } catch (e) {
        throw new Error("not valid JSON");
      }

      if (o === null || typeof o !== "object" || Array.isArray(o)) {
        throw new Error("JSON must be an object");
      }

      for (const k of KEYS) {
        if (!(k in o)) {
          throw new Error("missing key: " + k);
        }
      }

      for (const k of Object.keys(o)) {
        if (!KEYS.includes(k)) {
          throw new Error("unknown key: " + k);
        }
      }

      if (typeof o.type !== "string") {
        throw new Error("type must be a string");
      }

      checkType(o.type);

      for (const k of ["id", "from", "to", "body"]) {
        if (typeof o[k] !== "string") {
          throw new Error(k + " must be a string");
        }
      }

      for (const k of ["seq", "ts"]) {
        if (!Number.isInteger(o[k])) {
          throw new Error(k + " must be an integer");
        }
      }

      return {
        type: o.type,
        id: o.id,
        seq: o.seq,
        from: o.from,
        to: o.to,
        ts: o.ts,
        body: o.body
      };
    }
  };

  const text = {
    name: "text",

    encode(msg) {
      checkType(msg.type);

      for (const k of ["id", "from", "to"]) {
        if (String(msg[k]).includes("\n")) {
          throw new Error(k + " must not contain a newline");
        }
      }

      return "CHT/1 " + msg.type + "\n" +
        "id: " + msg.id + "\n" +
        "seq: " + msg.seq + "\n" +
        "from: " + msg.from + "\n" +
        "to: " + msg.to + "\n" +
        "ts: " + msg.ts + "\n" +
        "len: " + msg.body.length + "\n" +
        "\n" + msg.body;
    },

    decode(str) {
      const cut = str.indexOf("\n\n");

      if (cut < 0) {
        throw new Error("no empty line between headers and body");
      }

      const head = str.substring(0, cut);
      const body = str.substring(cut + 2);
      const lines = head.split("\n");

      if (lines.length !== 1 + HEADERS.length) {
        throw new Error(
          "expected " + HEADERS.length +
          " headers but found " + (lines.length - 1)
        );
      }

      if (!lines[0].startsWith("CHT/1 ")) {
        throw new Error(
          "bad start line (expected version CHT/1): " + lines[0]
        );
      }

      const type = lines[0].substring(6);
      checkType(type);

      const v = {};

      HEADERS.forEach((h, i) => {
        const prefix = h + ": ";

        if (!lines[i + 1].startsWith(prefix)) {
          throw new Error(
            "expected header '" + h + "' on line " + (i + 2)
          );
        }

        v[h] = lines[i + 1].substring(prefix.length);
      });

      for (const k of ["seq", "ts", "len"]) {
        if (!/^-?\d+$/.test(v[k])) {
          throw new Error(
            k + " must be a number but was '" + v[k] + "'"
          );
        }
      }

      if (Number(v.len) !== body.length) {
        throw new Error(
          "len says " + v.len +
          " but body has " + body.length + " chars"
        );
      }

      return {
        type: type,
        id: v.id,
        seq: Number(v.seq),
        from: v.from,
        to: v.to,
        ts: Number(v.ts),
        body: body
      };
    }
  };

  window.ChatProtocols = {
    json: json,
    text: text
  };
})();