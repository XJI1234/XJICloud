var __create = Object.create;
var __defProp = Object.defineProperty;
var __getOwnPropDesc = Object.getOwnPropertyDescriptor;
var __getOwnPropNames = Object.getOwnPropertyNames;
var __getProtoOf = Object.getPrototypeOf;
var __hasOwnProp = Object.prototype.hasOwnProperty;
var __commonJS = (cb, mod) => function __require() {
  return mod || (0, cb[__getOwnPropNames(cb)[0]])((mod = { exports: {} }).exports, mod), mod.exports;
};
var __copyProps = (to, from, except, desc) => {
  if (from && typeof from === "object" || typeof from === "function") {
    for (let key of __getOwnPropNames(from))
      if (!__hasOwnProp.call(to, key) && key !== except)
        __defProp(to, key, { get: () => from[key], enumerable: !(desc = __getOwnPropDesc(from, key)) || desc.enumerable });
  }
  return to;
};
var __toESM = (mod, isNodeMode, target) => (target = mod != null ? __create(__getProtoOf(mod)) : {}, __copyProps(
  // If the importer is in node compatibility mode or this is not an ESM
  // file that has been converted to a CommonJS file using a Babel-
  // compatible transform (i.e. "__esModule" has not been set), then set
  // "default" to the CommonJS "module.exports" for node compatibility.
  isNodeMode || !mod || !mod.__esModule ? __defProp(target, "default", { value: mod, enumerable: true }) : target,
  mod
));

// node_modules/.pnpm/xmlchars@2.2.0/node_modules/xmlchars/xml/1.0/ed5.js
var require_ed5 = __commonJS({
  "node_modules/.pnpm/xmlchars@2.2.0/node_modules/xmlchars/xml/1.0/ed5.js"(exports) {
    "use strict";
    Object.defineProperty(exports, "__esModule", { value: true });
    exports.CHAR = "	\n\r -\uD7FF\uE000-\uFFFD\u{10000}-\u{10FFFF}";
    exports.S = " 	\r\n";
    exports.NAME_START_CHAR = ":A-Z_a-z\xC0-\xD6\xD8-\xF6\xF8-\u02FF\u0370-\u037D\u037F-\u1FFF\u200C\u200D\u2070-\u218F\u2C00-\u2FEF\u3001-\uD7FF\uF900-\uFDCF\uFDF0-\uFFFD\u{10000}-\u{EFFFF}";
    exports.NAME_CHAR = "-" + exports.NAME_START_CHAR + ".0-9\xB7\u0300-\u036F\u203F-\u2040";
    exports.CHAR_RE = new RegExp("^[" + exports.CHAR + "]$", "u");
    exports.S_RE = new RegExp("^[" + exports.S + "]+$", "u");
    exports.NAME_START_CHAR_RE = new RegExp("^[" + exports.NAME_START_CHAR + "]$", "u");
    exports.NAME_CHAR_RE = new RegExp("^[" + exports.NAME_CHAR + "]$", "u");
    exports.NAME_RE = new RegExp("^[" + exports.NAME_START_CHAR + "][" + exports.NAME_CHAR + "]*$", "u");
    exports.NMTOKEN_RE = new RegExp("^[" + exports.NAME_CHAR + "]+$", "u");
    var TAB = 9;
    var NL = 10;
    var CR = 13;
    var SPACE = 32;
    exports.S_LIST = [SPACE, NL, CR, TAB];
    function isChar(c) {
      return c >= SPACE && c <= 55295 || c === NL || c === CR || c === TAB || c >= 57344 && c <= 65533 || c >= 65536 && c <= 1114111;
    }
    exports.isChar = isChar;
    function isS(c) {
      return c === SPACE || c === NL || c === CR || c === TAB;
    }
    exports.isS = isS;
    function isNameStartChar(c) {
      return c >= 65 && c <= 90 || c >= 97 && c <= 122 || c === 58 || c === 95 || c === 8204 || c === 8205 || c >= 192 && c <= 214 || c >= 216 && c <= 246 || c >= 248 && c <= 767 || c >= 880 && c <= 893 || c >= 895 && c <= 8191 || c >= 8304 && c <= 8591 || c >= 11264 && c <= 12271 || c >= 12289 && c <= 55295 || c >= 63744 && c <= 64975 || c >= 65008 && c <= 65533 || c >= 65536 && c <= 983039;
    }
    exports.isNameStartChar = isNameStartChar;
    function isNameChar(c) {
      return isNameStartChar(c) || c >= 48 && c <= 57 || c === 45 || c === 46 || c === 183 || c >= 768 && c <= 879 || c >= 8255 && c <= 8256;
    }
    exports.isNameChar = isNameChar;
  }
});

// node_modules/.pnpm/xmlchars@2.2.0/node_modules/xmlchars/xml/1.1/ed2.js
var require_ed2 = __commonJS({
  "node_modules/.pnpm/xmlchars@2.2.0/node_modules/xmlchars/xml/1.1/ed2.js"(exports) {
    "use strict";
    Object.defineProperty(exports, "__esModule", { value: true });
    exports.CHAR = "-\uD7FF\uE000-\uFFFD\u{10000}-\u{10FFFF}";
    exports.RESTRICTED_CHAR = "-\b\v\f-\x7F-\x84\x86-\x9F";
    exports.S = " 	\r\n";
    exports.NAME_START_CHAR = ":A-Z_a-z\xC0-\xD6\xD8-\xF6\xF8-\u02FF\u0370-\u037D\u037F-\u1FFF\u200C\u200D\u2070-\u218F\u2C00-\u2FEF\u3001-\uD7FF\uF900-\uFDCF\uFDF0-\uFFFD\u{10000}-\u{EFFFF}";
    exports.NAME_CHAR = "-" + exports.NAME_START_CHAR + ".0-9\xB7\u0300-\u036F\u203F-\u2040";
    exports.CHAR_RE = new RegExp("^[" + exports.CHAR + "]$", "u");
    exports.RESTRICTED_CHAR_RE = new RegExp("^[" + exports.RESTRICTED_CHAR + "]$", "u");
    exports.S_RE = new RegExp("^[" + exports.S + "]+$", "u");
    exports.NAME_START_CHAR_RE = new RegExp("^[" + exports.NAME_START_CHAR + "]$", "u");
    exports.NAME_CHAR_RE = new RegExp("^[" + exports.NAME_CHAR + "]$", "u");
    exports.NAME_RE = new RegExp("^[" + exports.NAME_START_CHAR + "][" + exports.NAME_CHAR + "]*$", "u");
    exports.NMTOKEN_RE = new RegExp("^[" + exports.NAME_CHAR + "]+$", "u");
    var TAB = 9;
    var NL = 10;
    var CR = 13;
    var SPACE = 32;
    exports.S_LIST = [SPACE, NL, CR, TAB];
    function isChar(c) {
      return c >= 1 && c <= 55295 || c >= 57344 && c <= 65533 || c >= 65536 && c <= 1114111;
    }
    exports.isChar = isChar;
    function isRestrictedChar(c) {
      return c >= 1 && c <= 8 || c === 11 || c === 12 || c >= 14 && c <= 31 || c >= 127 && c <= 132 || c >= 134 && c <= 159;
    }
    exports.isRestrictedChar = isRestrictedChar;
    function isCharAndNotRestricted(c) {
      return c === 9 || c === 10 || c === 13 || c > 31 && c < 127 || c === 133 || c > 159 && c <= 55295 || c >= 57344 && c <= 65533 || c >= 65536 && c <= 1114111;
    }
    exports.isCharAndNotRestricted = isCharAndNotRestricted;
    function isS(c) {
      return c === SPACE || c === NL || c === CR || c === TAB;
    }
    exports.isS = isS;
    function isNameStartChar(c) {
      return c >= 65 && c <= 90 || c >= 97 && c <= 122 || c === 58 || c === 95 || c === 8204 || c === 8205 || c >= 192 && c <= 214 || c >= 216 && c <= 246 || c >= 248 && c <= 767 || c >= 880 && c <= 893 || c >= 895 && c <= 8191 || c >= 8304 && c <= 8591 || c >= 11264 && c <= 12271 || c >= 12289 && c <= 55295 || c >= 63744 && c <= 64975 || c >= 65008 && c <= 65533 || c >= 65536 && c <= 983039;
    }
    exports.isNameStartChar = isNameStartChar;
    function isNameChar(c) {
      return isNameStartChar(c) || c >= 48 && c <= 57 || c === 45 || c === 46 || c === 183 || c >= 768 && c <= 879 || c >= 8255 && c <= 8256;
    }
    exports.isNameChar = isNameChar;
  }
});

// node_modules/.pnpm/xmlchars@2.2.0/node_modules/xmlchars/xmlns/1.0/ed3.js
var require_ed3 = __commonJS({
  "node_modules/.pnpm/xmlchars@2.2.0/node_modules/xmlchars/xmlns/1.0/ed3.js"(exports) {
    "use strict";
    Object.defineProperty(exports, "__esModule", { value: true });
    exports.NC_NAME_START_CHAR = "A-Z_a-z\xC0-\xD6\xD8-\xF6\xF8-\u02FF\u0370-\u037D\u037F-\u1FFF\u200C-\u200D\u2070-\u218F\u2C00-\u2FEF\u3001-\uD7FF\uF900-\uFDCF\uFDF0-\uFFFD\u{10000}-\u{EFFFF}";
    exports.NC_NAME_CHAR = "-" + exports.NC_NAME_START_CHAR + ".0-9\xB7\u0300-\u036F\u203F-\u2040";
    exports.NC_NAME_START_CHAR_RE = new RegExp("^[" + exports.NC_NAME_START_CHAR + "]$", "u");
    exports.NC_NAME_CHAR_RE = new RegExp("^[" + exports.NC_NAME_CHAR + "]$", "u");
    exports.NC_NAME_RE = new RegExp("^[" + exports.NC_NAME_START_CHAR + "][" + exports.NC_NAME_CHAR + "]*$", "u");
    function isNCNameStartChar(c) {
      return c >= 65 && c <= 90 || c === 95 || c >= 97 && c <= 122 || c >= 192 && c <= 214 || c >= 216 && c <= 246 || c >= 248 && c <= 767 || c >= 880 && c <= 893 || c >= 895 && c <= 8191 || c >= 8204 && c <= 8205 || c >= 8304 && c <= 8591 || c >= 11264 && c <= 12271 || c >= 12289 && c <= 55295 || c >= 63744 && c <= 64975 || c >= 65008 && c <= 65533 || c >= 65536 && c <= 983039;
    }
    exports.isNCNameStartChar = isNCNameStartChar;
    function isNCNameChar(c) {
      return isNCNameStartChar(c) || (c === 45 || c === 46 || c >= 48 && c <= 57 || c === 183 || c >= 768 && c <= 879 || c >= 8255 && c <= 8256);
    }
    exports.isNCNameChar = isNCNameChar;
  }
});

// node_modules/.pnpm/saxes@6.0.0/node_modules/saxes/saxes.js
var require_saxes = __commonJS({
  "node_modules/.pnpm/saxes@6.0.0/node_modules/saxes/saxes.js"(exports) {
    "use strict";
    Object.defineProperty(exports, "__esModule", { value: true });
    exports.SaxesParser = exports.EVENTS = void 0;
    var ed5 = require_ed5();
    var ed2 = require_ed2();
    var NSed3 = require_ed3();
    var isS = ed5.isS;
    var isChar10 = ed5.isChar;
    var isNameStartChar = ed5.isNameStartChar;
    var isNameChar = ed5.isNameChar;
    var S_LIST = ed5.S_LIST;
    var NAME_RE = ed5.NAME_RE;
    var isChar11 = ed2.isChar;
    var isNCNameStartChar = NSed3.isNCNameStartChar;
    var isNCNameChar = NSed3.isNCNameChar;
    var NC_NAME_RE = NSed3.NC_NAME_RE;
    var XML_NAMESPACE = "http://www.w3.org/XML/1998/namespace";
    var XMLNS_NAMESPACE = "http://www.w3.org/2000/xmlns/";
    var rootNS = {
      // eslint-disable-next-line @typescript-eslint/no-explicit-any, @typescript-eslint/no-unsafe-assignment
      __proto__: null,
      xml: XML_NAMESPACE,
      xmlns: XMLNS_NAMESPACE
    };
    var XML_ENTITIES = {
      // eslint-disable-next-line @typescript-eslint/no-explicit-any, @typescript-eslint/no-unsafe-assignment
      __proto__: null,
      amp: "&",
      gt: ">",
      lt: "<",
      quot: '"',
      apos: "'"
    };
    var EOC = -1;
    var NL_LIKE = -2;
    var S_BEGIN = 0;
    var S_BEGIN_WHITESPACE = 1;
    var S_DOCTYPE = 2;
    var S_DOCTYPE_QUOTE = 3;
    var S_DTD = 4;
    var S_DTD_QUOTED = 5;
    var S_DTD_OPEN_WAKA = 6;
    var S_DTD_OPEN_WAKA_BANG = 7;
    var S_DTD_COMMENT = 8;
    var S_DTD_COMMENT_ENDING = 9;
    var S_DTD_COMMENT_ENDED = 10;
    var S_DTD_PI = 11;
    var S_DTD_PI_ENDING = 12;
    var S_TEXT = 13;
    var S_ENTITY = 14;
    var S_OPEN_WAKA = 15;
    var S_OPEN_WAKA_BANG = 16;
    var S_COMMENT = 17;
    var S_COMMENT_ENDING = 18;
    var S_COMMENT_ENDED = 19;
    var S_CDATA = 20;
    var S_CDATA_ENDING = 21;
    var S_CDATA_ENDING_2 = 22;
    var S_PI_FIRST_CHAR = 23;
    var S_PI_REST = 24;
    var S_PI_BODY = 25;
    var S_PI_ENDING = 26;
    var S_XML_DECL_NAME_START = 27;
    var S_XML_DECL_NAME = 28;
    var S_XML_DECL_EQ = 29;
    var S_XML_DECL_VALUE_START = 30;
    var S_XML_DECL_VALUE = 31;
    var S_XML_DECL_SEPARATOR = 32;
    var S_XML_DECL_ENDING = 33;
    var S_OPEN_TAG = 34;
    var S_OPEN_TAG_SLASH = 35;
    var S_ATTRIB = 36;
    var S_ATTRIB_NAME = 37;
    var S_ATTRIB_NAME_SAW_WHITE = 38;
    var S_ATTRIB_VALUE = 39;
    var S_ATTRIB_VALUE_QUOTED = 40;
    var S_ATTRIB_VALUE_CLOSED = 41;
    var S_ATTRIB_VALUE_UNQUOTED = 42;
    var S_CLOSE_TAG = 43;
    var S_CLOSE_TAG_SAW_WHITE = 44;
    var TAB = 9;
    var NL = 10;
    var CR = 13;
    var SPACE = 32;
    var BANG = 33;
    var DQUOTE = 34;
    var AMP = 38;
    var SQUOTE = 39;
    var MINUS = 45;
    var FORWARD_SLASH = 47;
    var SEMICOLON = 59;
    var LESS = 60;
    var EQUAL = 61;
    var GREATER = 62;
    var QUESTION = 63;
    var OPEN_BRACKET = 91;
    var CLOSE_BRACKET = 93;
    var NEL = 133;
    var LS = 8232;
    var isQuote = (c) => c === DQUOTE || c === SQUOTE;
    var QUOTES = [DQUOTE, SQUOTE];
    var DOCTYPE_TERMINATOR = [...QUOTES, OPEN_BRACKET, GREATER];
    var DTD_TERMINATOR = [...QUOTES, LESS, CLOSE_BRACKET];
    var XML_DECL_NAME_TERMINATOR = [EQUAL, QUESTION, ...S_LIST];
    var ATTRIB_VALUE_UNQUOTED_TERMINATOR = [...S_LIST, GREATER, AMP, LESS];
    function nsPairCheck(parser, prefix, uri) {
      switch (prefix) {
        case "xml":
          if (uri !== XML_NAMESPACE) {
            parser.fail(`xml prefix must be bound to ${XML_NAMESPACE}.`);
          }
          break;
        case "xmlns":
          if (uri !== XMLNS_NAMESPACE) {
            parser.fail(`xmlns prefix must be bound to ${XMLNS_NAMESPACE}.`);
          }
          break;
        default:
      }
      switch (uri) {
        case XMLNS_NAMESPACE:
          parser.fail(prefix === "" ? `the default namespace may not be set to ${uri}.` : `may not assign a prefix (even "xmlns") to the URI ${XMLNS_NAMESPACE}.`);
          break;
        case XML_NAMESPACE:
          switch (prefix) {
            case "xml":
              break;
            case "":
              parser.fail(`the default namespace may not be set to ${uri}.`);
              break;
            default:
              parser.fail("may not assign the xml namespace to another prefix.");
          }
          break;
        default:
      }
    }
    function nsMappingCheck(parser, mapping) {
      for (const local of Object.keys(mapping)) {
        nsPairCheck(parser, local, mapping[local]);
      }
    }
    var isNCName = (name) => NC_NAME_RE.test(name);
    var isName = (name) => NAME_RE.test(name);
    var FORBIDDEN_START = 0;
    var FORBIDDEN_BRACKET = 1;
    var FORBIDDEN_BRACKET_BRACKET = 2;
    exports.EVENTS = [
      "xmldecl",
      "text",
      "processinginstruction",
      "doctype",
      "comment",
      "opentagstart",
      "attribute",
      "opentag",
      "closetag",
      "cdata",
      "error",
      "end",
      "ready"
    ];
    var EVENT_NAME_TO_HANDLER_NAME = {
      xmldecl: "xmldeclHandler",
      text: "textHandler",
      processinginstruction: "piHandler",
      doctype: "doctypeHandler",
      comment: "commentHandler",
      opentagstart: "openTagStartHandler",
      attribute: "attributeHandler",
      opentag: "openTagHandler",
      closetag: "closeTagHandler",
      cdata: "cdataHandler",
      error: "errorHandler",
      end: "endHandler",
      ready: "readyHandler"
    };
    var SaxesParser2 = class {
      /**
       * @param opt The parser options.
       */
      constructor(opt) {
        this.opt = opt !== null && opt !== void 0 ? opt : {};
        this.fragmentOpt = !!this.opt.fragment;
        const xmlnsOpt = this.xmlnsOpt = !!this.opt.xmlns;
        this.trackPosition = this.opt.position !== false;
        this.fileName = this.opt.fileName;
        if (xmlnsOpt) {
          this.nameStartCheck = isNCNameStartChar;
          this.nameCheck = isNCNameChar;
          this.isName = isNCName;
          this.processAttribs = this.processAttribsNS;
          this.pushAttrib = this.pushAttribNS;
          this.ns = Object.assign({ __proto__: null }, rootNS);
          const additional = this.opt.additionalNamespaces;
          if (additional != null) {
            nsMappingCheck(this, additional);
            Object.assign(this.ns, additional);
          }
        } else {
          this.nameStartCheck = isNameStartChar;
          this.nameCheck = isNameChar;
          this.isName = isName;
          this.processAttribs = this.processAttribsPlain;
          this.pushAttrib = this.pushAttribPlain;
        }
        this.stateTable = [
          /* eslint-disable @typescript-eslint/unbound-method */
          this.sBegin,
          this.sBeginWhitespace,
          this.sDoctype,
          this.sDoctypeQuote,
          this.sDTD,
          this.sDTDQuoted,
          this.sDTDOpenWaka,
          this.sDTDOpenWakaBang,
          this.sDTDComment,
          this.sDTDCommentEnding,
          this.sDTDCommentEnded,
          this.sDTDPI,
          this.sDTDPIEnding,
          this.sText,
          this.sEntity,
          this.sOpenWaka,
          this.sOpenWakaBang,
          this.sComment,
          this.sCommentEnding,
          this.sCommentEnded,
          this.sCData,
          this.sCDataEnding,
          this.sCDataEnding2,
          this.sPIFirstChar,
          this.sPIRest,
          this.sPIBody,
          this.sPIEnding,
          this.sXMLDeclNameStart,
          this.sXMLDeclName,
          this.sXMLDeclEq,
          this.sXMLDeclValueStart,
          this.sXMLDeclValue,
          this.sXMLDeclSeparator,
          this.sXMLDeclEnding,
          this.sOpenTag,
          this.sOpenTagSlash,
          this.sAttrib,
          this.sAttribName,
          this.sAttribNameSawWhite,
          this.sAttribValue,
          this.sAttribValueQuoted,
          this.sAttribValueClosed,
          this.sAttribValueUnquoted,
          this.sCloseTag,
          this.sCloseTagSawWhite
          /* eslint-enable @typescript-eslint/unbound-method */
        ];
        this._init();
      }
      /**
       * Indicates whether or not the parser is closed. If ``true``, wait for
       * the ``ready`` event to write again.
       */
      get closed() {
        return this._closed;
      }
      _init() {
        var _a;
        this.openWakaBang = "";
        this.text = "";
        this.name = "";
        this.piTarget = "";
        this.entity = "";
        this.q = null;
        this.tags = [];
        this.tag = null;
        this.topNS = null;
        this.chunk = "";
        this.chunkPosition = 0;
        this.i = 0;
        this.prevI = 0;
        this.carriedFromPrevious = void 0;
        this.forbiddenState = FORBIDDEN_START;
        this.attribList = [];
        const { fragmentOpt } = this;
        this.state = fragmentOpt ? S_TEXT : S_BEGIN;
        this.reportedTextBeforeRoot = this.reportedTextAfterRoot = this.closedRoot = this.sawRoot = fragmentOpt;
        this.xmlDeclPossible = !fragmentOpt;
        this.xmlDeclExpects = ["version"];
        this.entityReturnState = void 0;
        let { defaultXMLVersion } = this.opt;
        if (defaultXMLVersion === void 0) {
          if (this.opt.forceXMLVersion === true) {
            throw new Error("forceXMLVersion set but defaultXMLVersion is not set");
          }
          defaultXMLVersion = "1.0";
        }
        this.setXMLVersion(defaultXMLVersion);
        this.positionAtNewLine = 0;
        this.doctype = false;
        this._closed = false;
        this.xmlDecl = {
          version: void 0,
          encoding: void 0,
          standalone: void 0
        };
        this.line = 1;
        this.column = 0;
        this.ENTITIES = Object.create(XML_ENTITIES);
        (_a = this.readyHandler) === null || _a === void 0 ? void 0 : _a.call(this);
      }
      /**
       * The stream position the parser is currently looking at. This field is
       * zero-based.
       *
       * This field is not based on counting Unicode characters but is to be
       * interpreted as a plain index into a JavaScript string.
       */
      get position() {
        return this.chunkPosition + this.i;
      }
      /**
       * The column number of the next character to be read by the parser.  *
       * This field is zero-based. (The first column in a line is 0.)
       *
       * This field reports the index at which the next character would be in the
       * line if the line were represented as a JavaScript string.  Note that this
       * *can* be different to a count based on the number of *Unicode characters*
       * due to how JavaScript handles astral plane characters.
       *
       * See [[column]] for a number that corresponds to a count of Unicode
       * characters.
       */
      get columnIndex() {
        return this.position - this.positionAtNewLine;
      }
      /**
       * Set an event listener on an event. The parser supports one handler per
       * event type. If you try to set an event handler over an existing handler,
       * the old handler is silently overwritten.
       *
       * @param name The event to listen to.
       *
       * @param handler The handler to set.
       */
      on(name, handler) {
        this[EVENT_NAME_TO_HANDLER_NAME[name]] = handler;
      }
      /**
       * Unset an event handler.
       *
       * @parma name The event to stop listening to.
       */
      off(name) {
        this[EVENT_NAME_TO_HANDLER_NAME[name]] = void 0;
      }
      /**
       * Make an error object. The error object will have a message that contains
       * the ``fileName`` option passed at the creation of the parser. If position
       * tracking was turned on, it will also have line and column number
       * information.
       *
       * @param message The message describing the error to report.
       *
       * @returns An error object with a properly formatted message.
       */
      makeError(message) {
        var _a;
        let msg = (_a = this.fileName) !== null && _a !== void 0 ? _a : "";
        if (this.trackPosition) {
          if (msg.length > 0) {
            msg += ":";
          }
          msg += `${this.line}:${this.column}`;
        }
        if (msg.length > 0) {
          msg += ": ";
        }
        return new Error(msg + message);
      }
      /**
       * Report a parsing error. This method is made public so that client code may
       * check for issues that are outside the scope of this project and can report
       * errors.
       *
       * @param message The error to report.
       *
       * @returns this
       */
      fail(message) {
        const err = this.makeError(message);
        const handler = this.errorHandler;
        if (handler === void 0) {
          throw err;
        } else {
          handler(err);
        }
        return this;
      }
      /**
       * Write a XML data to the parser.
       *
       * @param chunk The XML data to write.
       *
       * @returns this
       */
      // We do need object for the type here. Yes, it often causes problems
      // but not in this case.
      write(chunk) {
        if (this.closed) {
          return this.fail("cannot write after close; assign an onready handler.");
        }
        let end = false;
        if (chunk === null) {
          end = true;
          chunk = "";
        } else if (typeof chunk === "object") {
          chunk = chunk.toString();
        }
        if (this.carriedFromPrevious !== void 0) {
          chunk = `${this.carriedFromPrevious}${chunk}`;
          this.carriedFromPrevious = void 0;
        }
        let limit = chunk.length;
        const lastCode = chunk.charCodeAt(limit - 1);
        if (!end && // A trailing CR or surrogate must be carried over to the next
        // chunk.
        (lastCode === CR || lastCode >= 55296 && lastCode <= 56319)) {
          this.carriedFromPrevious = chunk[limit - 1];
          limit--;
          chunk = chunk.slice(0, limit);
        }
        const { stateTable } = this;
        this.chunk = chunk;
        this.i = 0;
        while (this.i < limit) {
          stateTable[this.state].call(this);
        }
        this.chunkPosition += limit;
        return end ? this.end() : this;
      }
      /**
       * Close the current stream. Perform final well-formedness checks and reset
       * the parser tstate.
       *
       * @returns this
       */
      close() {
        return this.write(null);
      }
      /**
       * Get a single code point out of the current chunk. This updates the current
       * position if we do position tracking.
       *
       * This is the algorithm to use for XML 1.0.
       *
       * @returns The character read.
       */
      getCode10() {
        const { chunk, i } = this;
        this.prevI = i;
        this.i = i + 1;
        if (i >= chunk.length) {
          return EOC;
        }
        const code = chunk.charCodeAt(i);
        this.column++;
        if (code < 55296) {
          if (code >= SPACE || code === TAB) {
            return code;
          }
          switch (code) {
            case NL:
              this.line++;
              this.column = 0;
              this.positionAtNewLine = this.position;
              return NL;
            case CR:
              if (chunk.charCodeAt(i + 1) === NL) {
                this.i = i + 2;
              }
              this.line++;
              this.column = 0;
              this.positionAtNewLine = this.position;
              return NL_LIKE;
            default:
              this.fail("disallowed character.");
              return code;
          }
        }
        if (code > 56319) {
          if (!(code >= 57344 && code <= 65533)) {
            this.fail("disallowed character.");
          }
          return code;
        }
        const final = 65536 + (code - 55296) * 1024 + (chunk.charCodeAt(i + 1) - 56320);
        this.i = i + 2;
        if (final > 1114111) {
          this.fail("disallowed character.");
        }
        return final;
      }
      /**
       * Get a single code point out of the current chunk. This updates the current
       * position if we do position tracking.
       *
       * This is the algorithm to use for XML 1.1.
       *
       * @returns {number} The character read.
       */
      getCode11() {
        const { chunk, i } = this;
        this.prevI = i;
        this.i = i + 1;
        if (i >= chunk.length) {
          return EOC;
        }
        const code = chunk.charCodeAt(i);
        this.column++;
        if (code < 55296) {
          if (code > 31 && code < 127 || code > 159 && code !== LS || code === TAB) {
            return code;
          }
          switch (code) {
            case NL:
              this.line++;
              this.column = 0;
              this.positionAtNewLine = this.position;
              return NL;
            case CR: {
              const next = chunk.charCodeAt(i + 1);
              if (next === NL || next === NEL) {
                this.i = i + 2;
              }
            }
            /* yes, fall through */
            case NEL:
            // 0x85
            case LS:
              this.line++;
              this.column = 0;
              this.positionAtNewLine = this.position;
              return NL_LIKE;
            default:
              this.fail("disallowed character.");
              return code;
          }
        }
        if (code > 56319) {
          if (!(code >= 57344 && code <= 65533)) {
            this.fail("disallowed character.");
          }
          return code;
        }
        const final = 65536 + (code - 55296) * 1024 + (chunk.charCodeAt(i + 1) - 56320);
        this.i = i + 2;
        if (final > 1114111) {
          this.fail("disallowed character.");
        }
        return final;
      }
      /**
       * Like ``getCode`` but with the return value normalized so that ``NL`` is
       * returned for ``NL_LIKE``.
       */
      getCodeNorm() {
        const c = this.getCode();
        return c === NL_LIKE ? NL : c;
      }
      unget() {
        this.i = this.prevI;
        this.column--;
      }
      /**
       * Capture characters into a buffer until encountering one of a set of
       * characters.
       *
       * @param chars An array of codepoints. Encountering a character in the array
       * ends the capture. (``chars`` may safely contain ``NL``.)
       *
       * @return The character code that made the capture end, or ``EOC`` if we hit
       * the end of the chunk. The return value cannot be NL_LIKE: NL is returned
       * instead.
       */
      captureTo(chars) {
        let { i: start } = this;
        const { chunk } = this;
        while (true) {
          const c = this.getCode();
          const isNLLike = c === NL_LIKE;
          const final = isNLLike ? NL : c;
          if (final === EOC || chars.includes(final)) {
            this.text += chunk.slice(start, this.prevI);
            return final;
          }
          if (isNLLike) {
            this.text += `${chunk.slice(start, this.prevI)}
`;
            start = this.i;
          }
        }
      }
      /**
       * Capture characters into a buffer until encountering a character.
       *
       * @param char The codepoint that ends the capture. **NOTE ``char`` MAY NOT
       * CONTAIN ``NL``.** Passing ``NL`` will result in buggy behavior.
       *
       * @return ``true`` if we ran into the character. Otherwise, we ran into the
       * end of the current chunk.
       */
      captureToChar(char) {
        let { i: start } = this;
        const { chunk } = this;
        while (true) {
          let c = this.getCode();
          switch (c) {
            case NL_LIKE:
              this.text += `${chunk.slice(start, this.prevI)}
`;
              start = this.i;
              c = NL;
              break;
            case EOC:
              this.text += chunk.slice(start);
              return false;
            default:
          }
          if (c === char) {
            this.text += chunk.slice(start, this.prevI);
            return true;
          }
        }
      }
      /**
       * Capture characters that satisfy ``isNameChar`` into the ``name`` field of
       * this parser.
       *
       * @return The character code that made the test fail, or ``EOC`` if we hit
       * the end of the chunk. The return value cannot be NL_LIKE: NL is returned
       * instead.
       */
      captureNameChars() {
        const { chunk, i: start } = this;
        while (true) {
          const c = this.getCode();
          if (c === EOC) {
            this.name += chunk.slice(start);
            return EOC;
          }
          if (!isNameChar(c)) {
            this.name += chunk.slice(start, this.prevI);
            return c === NL_LIKE ? NL : c;
          }
        }
      }
      /**
       * Skip white spaces.
       *
       * @return The character that ended the skip, or ``EOC`` if we hit
       * the end of the chunk. The return value cannot be NL_LIKE: NL is returned
       * instead.
       */
      skipSpaces() {
        while (true) {
          const c = this.getCodeNorm();
          if (c === EOC || !isS(c)) {
            return c;
          }
        }
      }
      setXMLVersion(version) {
        this.currentXMLVersion = version;
        if (version === "1.0") {
          this.isChar = isChar10;
          this.getCode = this.getCode10;
        } else {
          this.isChar = isChar11;
          this.getCode = this.getCode11;
        }
      }
      // STATE ENGINE METHODS
      // This needs to be a state separate from S_BEGIN_WHITESPACE because we want
      // to be sure never to come back to this state later.
      sBegin() {
        if (this.chunk.charCodeAt(0) === 65279) {
          this.i++;
          this.column++;
        }
        this.state = S_BEGIN_WHITESPACE;
      }
      sBeginWhitespace() {
        const iBefore = this.i;
        const c = this.skipSpaces();
        if (this.prevI !== iBefore) {
          this.xmlDeclPossible = false;
        }
        switch (c) {
          case LESS:
            this.state = S_OPEN_WAKA;
            if (this.text.length !== 0) {
              throw new Error("no-empty text at start");
            }
            break;
          case EOC:
            break;
          default:
            this.unget();
            this.state = S_TEXT;
            this.xmlDeclPossible = false;
        }
      }
      sDoctype() {
        var _a;
        const c = this.captureTo(DOCTYPE_TERMINATOR);
        switch (c) {
          case GREATER: {
            (_a = this.doctypeHandler) === null || _a === void 0 ? void 0 : _a.call(this, this.text);
            this.text = "";
            this.state = S_TEXT;
            this.doctype = true;
            break;
          }
          case EOC:
            break;
          default:
            this.text += String.fromCodePoint(c);
            if (c === OPEN_BRACKET) {
              this.state = S_DTD;
            } else if (isQuote(c)) {
              this.state = S_DOCTYPE_QUOTE;
              this.q = c;
            }
        }
      }
      sDoctypeQuote() {
        const q = this.q;
        if (this.captureToChar(q)) {
          this.text += String.fromCodePoint(q);
          this.q = null;
          this.state = S_DOCTYPE;
        }
      }
      sDTD() {
        const c = this.captureTo(DTD_TERMINATOR);
        if (c === EOC) {
          return;
        }
        this.text += String.fromCodePoint(c);
        if (c === CLOSE_BRACKET) {
          this.state = S_DOCTYPE;
        } else if (c === LESS) {
          this.state = S_DTD_OPEN_WAKA;
        } else if (isQuote(c)) {
          this.state = S_DTD_QUOTED;
          this.q = c;
        }
      }
      sDTDQuoted() {
        const q = this.q;
        if (this.captureToChar(q)) {
          this.text += String.fromCodePoint(q);
          this.state = S_DTD;
          this.q = null;
        }
      }
      sDTDOpenWaka() {
        const c = this.getCodeNorm();
        this.text += String.fromCodePoint(c);
        switch (c) {
          case BANG:
            this.state = S_DTD_OPEN_WAKA_BANG;
            this.openWakaBang = "";
            break;
          case QUESTION:
            this.state = S_DTD_PI;
            break;
          default:
            this.state = S_DTD;
        }
      }
      sDTDOpenWakaBang() {
        const char = String.fromCodePoint(this.getCodeNorm());
        const owb = this.openWakaBang += char;
        this.text += char;
        if (owb !== "-") {
          this.state = owb === "--" ? S_DTD_COMMENT : S_DTD;
          this.openWakaBang = "";
        }
      }
      sDTDComment() {
        if (this.captureToChar(MINUS)) {
          this.text += "-";
          this.state = S_DTD_COMMENT_ENDING;
        }
      }
      sDTDCommentEnding() {
        const c = this.getCodeNorm();
        this.text += String.fromCodePoint(c);
        this.state = c === MINUS ? S_DTD_COMMENT_ENDED : S_DTD_COMMENT;
      }
      sDTDCommentEnded() {
        const c = this.getCodeNorm();
        this.text += String.fromCodePoint(c);
        if (c === GREATER) {
          this.state = S_DTD;
        } else {
          this.fail("malformed comment.");
          this.state = S_DTD_COMMENT;
        }
      }
      sDTDPI() {
        if (this.captureToChar(QUESTION)) {
          this.text += "?";
          this.state = S_DTD_PI_ENDING;
        }
      }
      sDTDPIEnding() {
        const c = this.getCodeNorm();
        this.text += String.fromCodePoint(c);
        if (c === GREATER) {
          this.state = S_DTD;
        }
      }
      sText() {
        if (this.tags.length !== 0) {
          this.handleTextInRoot();
        } else {
          this.handleTextOutsideRoot();
        }
      }
      sEntity() {
        let { i: start } = this;
        const { chunk } = this;
        loop:
          while (true) {
            switch (this.getCode()) {
              case NL_LIKE:
                this.entity += `${chunk.slice(start, this.prevI)}
`;
                start = this.i;
                break;
              case SEMICOLON: {
                const { entityReturnState } = this;
                const entity = this.entity + chunk.slice(start, this.prevI);
                this.state = entityReturnState;
                let parsed;
                if (entity === "") {
                  this.fail("empty entity name.");
                  parsed = "&;";
                } else {
                  parsed = this.parseEntity(entity);
                  this.entity = "";
                }
                if (entityReturnState !== S_TEXT || this.textHandler !== void 0) {
                  this.text += parsed;
                }
                break loop;
              }
              case EOC:
                this.entity += chunk.slice(start);
                break loop;
              default:
            }
          }
      }
      sOpenWaka() {
        const c = this.getCode();
        if (isNameStartChar(c)) {
          this.state = S_OPEN_TAG;
          this.unget();
          this.xmlDeclPossible = false;
        } else {
          switch (c) {
            case FORWARD_SLASH:
              this.state = S_CLOSE_TAG;
              this.xmlDeclPossible = false;
              break;
            case BANG:
              this.state = S_OPEN_WAKA_BANG;
              this.openWakaBang = "";
              this.xmlDeclPossible = false;
              break;
            case QUESTION:
              this.state = S_PI_FIRST_CHAR;
              break;
            default:
              this.fail("disallowed character in tag name");
              this.state = S_TEXT;
              this.xmlDeclPossible = false;
          }
        }
      }
      sOpenWakaBang() {
        this.openWakaBang += String.fromCodePoint(this.getCodeNorm());
        switch (this.openWakaBang) {
          case "[CDATA[":
            if (!this.sawRoot && !this.reportedTextBeforeRoot) {
              this.fail("text data outside of root node.");
              this.reportedTextBeforeRoot = true;
            }
            if (this.closedRoot && !this.reportedTextAfterRoot) {
              this.fail("text data outside of root node.");
              this.reportedTextAfterRoot = true;
            }
            this.state = S_CDATA;
            this.openWakaBang = "";
            break;
          case "--":
            this.state = S_COMMENT;
            this.openWakaBang = "";
            break;
          case "DOCTYPE":
            this.state = S_DOCTYPE;
            if (this.doctype || this.sawRoot) {
              this.fail("inappropriately located doctype declaration.");
            }
            this.openWakaBang = "";
            break;
          default:
            if (this.openWakaBang.length >= 7) {
              this.fail("incorrect syntax.");
            }
        }
      }
      sComment() {
        if (this.captureToChar(MINUS)) {
          this.state = S_COMMENT_ENDING;
        }
      }
      sCommentEnding() {
        var _a;
        const c = this.getCodeNorm();
        if (c === MINUS) {
          this.state = S_COMMENT_ENDED;
          (_a = this.commentHandler) === null || _a === void 0 ? void 0 : _a.call(this, this.text);
          this.text = "";
        } else {
          this.text += `-${String.fromCodePoint(c)}`;
          this.state = S_COMMENT;
        }
      }
      sCommentEnded() {
        const c = this.getCodeNorm();
        if (c !== GREATER) {
          this.fail("malformed comment.");
          this.text += `--${String.fromCodePoint(c)}`;
          this.state = S_COMMENT;
        } else {
          this.state = S_TEXT;
        }
      }
      sCData() {
        if (this.captureToChar(CLOSE_BRACKET)) {
          this.state = S_CDATA_ENDING;
        }
      }
      sCDataEnding() {
        const c = this.getCodeNorm();
        if (c === CLOSE_BRACKET) {
          this.state = S_CDATA_ENDING_2;
        } else {
          this.text += `]${String.fromCodePoint(c)}`;
          this.state = S_CDATA;
        }
      }
      sCDataEnding2() {
        var _a;
        const c = this.getCodeNorm();
        switch (c) {
          case GREATER: {
            (_a = this.cdataHandler) === null || _a === void 0 ? void 0 : _a.call(this, this.text);
            this.text = "";
            this.state = S_TEXT;
            break;
          }
          case CLOSE_BRACKET:
            this.text += "]";
            break;
          default:
            this.text += `]]${String.fromCodePoint(c)}`;
            this.state = S_CDATA;
        }
      }
      // We need this separate state to check the first character fo the pi target
      // with this.nameStartCheck which allows less characters than this.nameCheck.
      sPIFirstChar() {
        const c = this.getCodeNorm();
        if (this.nameStartCheck(c)) {
          this.piTarget += String.fromCodePoint(c);
          this.state = S_PI_REST;
        } else if (c === QUESTION || isS(c)) {
          this.fail("processing instruction without a target.");
          this.state = c === QUESTION ? S_PI_ENDING : S_PI_BODY;
        } else {
          this.fail("disallowed character in processing instruction name.");
          this.piTarget += String.fromCodePoint(c);
          this.state = S_PI_REST;
        }
      }
      sPIRest() {
        const { chunk, i: start } = this;
        while (true) {
          const c = this.getCodeNorm();
          if (c === EOC) {
            this.piTarget += chunk.slice(start);
            return;
          }
          if (!this.nameCheck(c)) {
            this.piTarget += chunk.slice(start, this.prevI);
            const isQuestion = c === QUESTION;
            if (isQuestion || isS(c)) {
              if (this.piTarget === "xml") {
                if (!this.xmlDeclPossible) {
                  this.fail("an XML declaration must be at the start of the document.");
                }
                this.state = isQuestion ? S_XML_DECL_ENDING : S_XML_DECL_NAME_START;
              } else {
                this.state = isQuestion ? S_PI_ENDING : S_PI_BODY;
              }
            } else {
              this.fail("disallowed character in processing instruction name.");
              this.piTarget += String.fromCodePoint(c);
            }
            break;
          }
        }
      }
      sPIBody() {
        if (this.text.length === 0) {
          const c = this.getCodeNorm();
          if (c === QUESTION) {
            this.state = S_PI_ENDING;
          } else if (!isS(c)) {
            this.text = String.fromCodePoint(c);
          }
        } else if (this.captureToChar(QUESTION)) {
          this.state = S_PI_ENDING;
        }
      }
      sPIEnding() {
        var _a;
        const c = this.getCodeNorm();
        if (c === GREATER) {
          const { piTarget } = this;
          if (piTarget.toLowerCase() === "xml") {
            this.fail("the XML declaration must appear at the start of the document.");
          }
          (_a = this.piHandler) === null || _a === void 0 ? void 0 : _a.call(this, {
            target: piTarget,
            body: this.text
          });
          this.piTarget = this.text = "";
          this.state = S_TEXT;
        } else if (c === QUESTION) {
          this.text += "?";
        } else {
          this.text += `?${String.fromCodePoint(c)}`;
          this.state = S_PI_BODY;
        }
        this.xmlDeclPossible = false;
      }
      sXMLDeclNameStart() {
        const c = this.skipSpaces();
        if (c === QUESTION) {
          this.state = S_XML_DECL_ENDING;
          return;
        }
        if (c !== EOC) {
          this.state = S_XML_DECL_NAME;
          this.name = String.fromCodePoint(c);
        }
      }
      sXMLDeclName() {
        const c = this.captureTo(XML_DECL_NAME_TERMINATOR);
        if (c === QUESTION) {
          this.state = S_XML_DECL_ENDING;
          this.name += this.text;
          this.text = "";
          this.fail("XML declaration is incomplete.");
          return;
        }
        if (!(isS(c) || c === EQUAL)) {
          return;
        }
        this.name += this.text;
        this.text = "";
        if (!this.xmlDeclExpects.includes(this.name)) {
          switch (this.name.length) {
            case 0:
              this.fail("did not expect any more name/value pairs.");
              break;
            case 1:
              this.fail(`expected the name ${this.xmlDeclExpects[0]}.`);
              break;
            default:
              this.fail(`expected one of ${this.xmlDeclExpects.join(", ")}`);
          }
        }
        this.state = c === EQUAL ? S_XML_DECL_VALUE_START : S_XML_DECL_EQ;
      }
      sXMLDeclEq() {
        const c = this.getCodeNorm();
        if (c === QUESTION) {
          this.state = S_XML_DECL_ENDING;
          this.fail("XML declaration is incomplete.");
          return;
        }
        if (isS(c)) {
          return;
        }
        if (c !== EQUAL) {
          this.fail("value required.");
        }
        this.state = S_XML_DECL_VALUE_START;
      }
      sXMLDeclValueStart() {
        const c = this.getCodeNorm();
        if (c === QUESTION) {
          this.state = S_XML_DECL_ENDING;
          this.fail("XML declaration is incomplete.");
          return;
        }
        if (isS(c)) {
          return;
        }
        if (!isQuote(c)) {
          this.fail("value must be quoted.");
          this.q = SPACE;
        } else {
          this.q = c;
        }
        this.state = S_XML_DECL_VALUE;
      }
      sXMLDeclValue() {
        const c = this.captureTo([this.q, QUESTION]);
        if (c === QUESTION) {
          this.state = S_XML_DECL_ENDING;
          this.text = "";
          this.fail("XML declaration is incomplete.");
          return;
        }
        if (c === EOC) {
          return;
        }
        const value = this.text;
        this.text = "";
        switch (this.name) {
          case "version": {
            this.xmlDeclExpects = ["encoding", "standalone"];
            const version = value;
            this.xmlDecl.version = version;
            if (!/^1\.[0-9]+$/.test(version)) {
              this.fail("version number must match /^1\\.[0-9]+$/.");
            } else if (!this.opt.forceXMLVersion) {
              this.setXMLVersion(version);
            }
            break;
          }
          case "encoding":
            if (!/^[A-Za-z][A-Za-z0-9._-]*$/.test(value)) {
              this.fail("encoding value must match /^[A-Za-z0-9][A-Za-z0-9._-]*$/.");
            }
            this.xmlDeclExpects = ["standalone"];
            this.xmlDecl.encoding = value;
            break;
          case "standalone":
            if (value !== "yes" && value !== "no") {
              this.fail('standalone value must match "yes" or "no".');
            }
            this.xmlDeclExpects = [];
            this.xmlDecl.standalone = value;
            break;
          default:
        }
        this.name = "";
        this.state = S_XML_DECL_SEPARATOR;
      }
      sXMLDeclSeparator() {
        const c = this.getCodeNorm();
        if (c === QUESTION) {
          this.state = S_XML_DECL_ENDING;
          return;
        }
        if (!isS(c)) {
          this.fail("whitespace required.");
          this.unget();
        }
        this.state = S_XML_DECL_NAME_START;
      }
      sXMLDeclEnding() {
        var _a;
        const c = this.getCodeNorm();
        if (c === GREATER) {
          if (this.piTarget !== "xml") {
            this.fail("processing instructions are not allowed before root.");
          } else if (this.name !== "version" && this.xmlDeclExpects.includes("version")) {
            this.fail("XML declaration must contain a version.");
          }
          (_a = this.xmldeclHandler) === null || _a === void 0 ? void 0 : _a.call(this, this.xmlDecl);
          this.name = "";
          this.piTarget = this.text = "";
          this.state = S_TEXT;
        } else {
          this.fail("The character ? is disallowed anywhere in XML declarations.");
        }
        this.xmlDeclPossible = false;
      }
      sOpenTag() {
        var _a;
        const c = this.captureNameChars();
        if (c === EOC) {
          return;
        }
        const tag = this.tag = {
          name: this.name,
          attributes: /* @__PURE__ */ Object.create(null)
        };
        this.name = "";
        if (this.xmlnsOpt) {
          this.topNS = tag.ns = /* @__PURE__ */ Object.create(null);
        }
        (_a = this.openTagStartHandler) === null || _a === void 0 ? void 0 : _a.call(this, tag);
        this.sawRoot = true;
        if (!this.fragmentOpt && this.closedRoot) {
          this.fail("documents may contain only one root.");
        }
        switch (c) {
          case GREATER:
            this.openTag();
            break;
          case FORWARD_SLASH:
            this.state = S_OPEN_TAG_SLASH;
            break;
          default:
            if (!isS(c)) {
              this.fail("disallowed character in tag name.");
            }
            this.state = S_ATTRIB;
        }
      }
      sOpenTagSlash() {
        if (this.getCode() === GREATER) {
          this.openSelfClosingTag();
        } else {
          this.fail("forward-slash in opening tag not followed by >.");
          this.state = S_ATTRIB;
        }
      }
      sAttrib() {
        const c = this.skipSpaces();
        if (c === EOC) {
          return;
        }
        if (isNameStartChar(c)) {
          this.unget();
          this.state = S_ATTRIB_NAME;
        } else if (c === GREATER) {
          this.openTag();
        } else if (c === FORWARD_SLASH) {
          this.state = S_OPEN_TAG_SLASH;
        } else {
          this.fail("disallowed character in attribute name.");
        }
      }
      sAttribName() {
        const c = this.captureNameChars();
        if (c === EQUAL) {
          this.state = S_ATTRIB_VALUE;
        } else if (isS(c)) {
          this.state = S_ATTRIB_NAME_SAW_WHITE;
        } else if (c === GREATER) {
          this.fail("attribute without value.");
          this.pushAttrib(this.name, this.name);
          this.name = this.text = "";
          this.openTag();
        } else if (c !== EOC) {
          this.fail("disallowed character in attribute name.");
        }
      }
      sAttribNameSawWhite() {
        const c = this.skipSpaces();
        switch (c) {
          case EOC:
            return;
          case EQUAL:
            this.state = S_ATTRIB_VALUE;
            break;
          default:
            this.fail("attribute without value.");
            this.text = "";
            this.name = "";
            if (c === GREATER) {
              this.openTag();
            } else if (isNameStartChar(c)) {
              this.unget();
              this.state = S_ATTRIB_NAME;
            } else {
              this.fail("disallowed character in attribute name.");
              this.state = S_ATTRIB;
            }
        }
      }
      sAttribValue() {
        const c = this.getCodeNorm();
        if (isQuote(c)) {
          this.q = c;
          this.state = S_ATTRIB_VALUE_QUOTED;
        } else if (!isS(c)) {
          this.fail("unquoted attribute value.");
          this.state = S_ATTRIB_VALUE_UNQUOTED;
          this.unget();
        }
      }
      sAttribValueQuoted() {
        const { q, chunk } = this;
        let { i: start } = this;
        while (true) {
          switch (this.getCode()) {
            case q:
              this.pushAttrib(this.name, this.text + chunk.slice(start, this.prevI));
              this.name = this.text = "";
              this.q = null;
              this.state = S_ATTRIB_VALUE_CLOSED;
              return;
            case AMP:
              this.text += chunk.slice(start, this.prevI);
              this.state = S_ENTITY;
              this.entityReturnState = S_ATTRIB_VALUE_QUOTED;
              return;
            case NL:
            case NL_LIKE:
            case TAB:
              this.text += `${chunk.slice(start, this.prevI)} `;
              start = this.i;
              break;
            case LESS:
              this.text += chunk.slice(start, this.prevI);
              this.fail("disallowed character.");
              return;
            case EOC:
              this.text += chunk.slice(start);
              return;
            default:
          }
        }
      }
      sAttribValueClosed() {
        const c = this.getCodeNorm();
        if (isS(c)) {
          this.state = S_ATTRIB;
        } else if (c === GREATER) {
          this.openTag();
        } else if (c === FORWARD_SLASH) {
          this.state = S_OPEN_TAG_SLASH;
        } else if (isNameStartChar(c)) {
          this.fail("no whitespace between attributes.");
          this.unget();
          this.state = S_ATTRIB_NAME;
        } else {
          this.fail("disallowed character in attribute name.");
        }
      }
      sAttribValueUnquoted() {
        const c = this.captureTo(ATTRIB_VALUE_UNQUOTED_TERMINATOR);
        switch (c) {
          case AMP:
            this.state = S_ENTITY;
            this.entityReturnState = S_ATTRIB_VALUE_UNQUOTED;
            break;
          case LESS:
            this.fail("disallowed character.");
            break;
          case EOC:
            break;
          default:
            if (this.text.includes("]]>")) {
              this.fail('the string "]]>" is disallowed in char data.');
            }
            this.pushAttrib(this.name, this.text);
            this.name = this.text = "";
            if (c === GREATER) {
              this.openTag();
            } else {
              this.state = S_ATTRIB;
            }
        }
      }
      sCloseTag() {
        const c = this.captureNameChars();
        if (c === GREATER) {
          this.closeTag();
        } else if (isS(c)) {
          this.state = S_CLOSE_TAG_SAW_WHITE;
        } else if (c !== EOC) {
          this.fail("disallowed character in closing tag.");
        }
      }
      sCloseTagSawWhite() {
        switch (this.skipSpaces()) {
          case GREATER:
            this.closeTag();
            break;
          case EOC:
            break;
          default:
            this.fail("disallowed character in closing tag.");
        }
      }
      // END OF STATE ENGINE METHODS
      handleTextInRoot() {
        let { i: start, forbiddenState } = this;
        const { chunk, textHandler: handler } = this;
        scanLoop:
          while (true) {
            switch (this.getCode()) {
              case LESS: {
                this.state = S_OPEN_WAKA;
                if (handler !== void 0) {
                  const { text } = this;
                  const slice = chunk.slice(start, this.prevI);
                  if (text.length !== 0) {
                    handler(text + slice);
                    this.text = "";
                  } else if (slice.length !== 0) {
                    handler(slice);
                  }
                }
                forbiddenState = FORBIDDEN_START;
                break scanLoop;
              }
              case AMP:
                this.state = S_ENTITY;
                this.entityReturnState = S_TEXT;
                if (handler !== void 0) {
                  this.text += chunk.slice(start, this.prevI);
                }
                forbiddenState = FORBIDDEN_START;
                break scanLoop;
              case CLOSE_BRACKET:
                switch (forbiddenState) {
                  case FORBIDDEN_START:
                    forbiddenState = FORBIDDEN_BRACKET;
                    break;
                  case FORBIDDEN_BRACKET:
                    forbiddenState = FORBIDDEN_BRACKET_BRACKET;
                    break;
                  case FORBIDDEN_BRACKET_BRACKET:
                    break;
                  default:
                    throw new Error("impossible state");
                }
                break;
              case GREATER:
                if (forbiddenState === FORBIDDEN_BRACKET_BRACKET) {
                  this.fail('the string "]]>" is disallowed in char data.');
                }
                forbiddenState = FORBIDDEN_START;
                break;
              case NL_LIKE:
                if (handler !== void 0) {
                  this.text += `${chunk.slice(start, this.prevI)}
`;
                }
                start = this.i;
                forbiddenState = FORBIDDEN_START;
                break;
              case EOC:
                if (handler !== void 0) {
                  this.text += chunk.slice(start);
                }
                break scanLoop;
              default:
                forbiddenState = FORBIDDEN_START;
            }
          }
        this.forbiddenState = forbiddenState;
      }
      handleTextOutsideRoot() {
        let { i: start } = this;
        const { chunk, textHandler: handler } = this;
        let nonSpace = false;
        outRootLoop:
          while (true) {
            const code = this.getCode();
            switch (code) {
              case LESS: {
                this.state = S_OPEN_WAKA;
                if (handler !== void 0) {
                  const { text } = this;
                  const slice = chunk.slice(start, this.prevI);
                  if (text.length !== 0) {
                    handler(text + slice);
                    this.text = "";
                  } else if (slice.length !== 0) {
                    handler(slice);
                  }
                }
                break outRootLoop;
              }
              case AMP:
                this.state = S_ENTITY;
                this.entityReturnState = S_TEXT;
                if (handler !== void 0) {
                  this.text += chunk.slice(start, this.prevI);
                }
                nonSpace = true;
                break outRootLoop;
              case NL_LIKE:
                if (handler !== void 0) {
                  this.text += `${chunk.slice(start, this.prevI)}
`;
                }
                start = this.i;
                break;
              case EOC:
                if (handler !== void 0) {
                  this.text += chunk.slice(start);
                }
                break outRootLoop;
              default:
                if (!isS(code)) {
                  nonSpace = true;
                }
            }
          }
        if (!nonSpace) {
          return;
        }
        if (!this.sawRoot && !this.reportedTextBeforeRoot) {
          this.fail("text data outside of root node.");
          this.reportedTextBeforeRoot = true;
        }
        if (this.closedRoot && !this.reportedTextAfterRoot) {
          this.fail("text data outside of root node.");
          this.reportedTextAfterRoot = true;
        }
      }
      pushAttribNS(name, value) {
        var _a;
        const { prefix, local } = this.qname(name);
        const attr = { name, prefix, local, value };
        this.attribList.push(attr);
        (_a = this.attributeHandler) === null || _a === void 0 ? void 0 : _a.call(this, attr);
        if (prefix === "xmlns") {
          const trimmed = value.trim();
          if (this.currentXMLVersion === "1.0" && trimmed === "") {
            this.fail("invalid attempt to undefine prefix in XML 1.0");
          }
          this.topNS[local] = trimmed;
          nsPairCheck(this, local, trimmed);
        } else if (name === "xmlns") {
          const trimmed = value.trim();
          this.topNS[""] = trimmed;
          nsPairCheck(this, "", trimmed);
        }
      }
      pushAttribPlain(name, value) {
        var _a;
        const attr = { name, value };
        this.attribList.push(attr);
        (_a = this.attributeHandler) === null || _a === void 0 ? void 0 : _a.call(this, attr);
      }
      /**
       * End parsing. This performs final well-formedness checks and resets the
       * parser to a clean state.
       *
       * @returns this
       */
      end() {
        var _a, _b;
        if (!this.sawRoot) {
          this.fail("document must contain a root element.");
        }
        const { tags } = this;
        while (tags.length > 0) {
          const tag = tags.pop();
          this.fail(`unclosed tag: ${tag.name}`);
        }
        if (this.state !== S_BEGIN && this.state !== S_TEXT) {
          this.fail("unexpected end.");
        }
        const { text } = this;
        if (text.length !== 0) {
          (_a = this.textHandler) === null || _a === void 0 ? void 0 : _a.call(this, text);
          this.text = "";
        }
        this._closed = true;
        (_b = this.endHandler) === null || _b === void 0 ? void 0 : _b.call(this);
        this._init();
        return this;
      }
      /**
       * Resolve a namespace prefix.
       *
       * @param prefix The prefix to resolve.
       *
       * @returns The namespace URI or ``undefined`` if the prefix is not defined.
       */
      resolve(prefix) {
        var _a, _b;
        let uri = this.topNS[prefix];
        if (uri !== void 0) {
          return uri;
        }
        const { tags } = this;
        for (let index = tags.length - 1; index >= 0; index--) {
          uri = tags[index].ns[prefix];
          if (uri !== void 0) {
            return uri;
          }
        }
        uri = this.ns[prefix];
        if (uri !== void 0) {
          return uri;
        }
        return (_b = (_a = this.opt).resolvePrefix) === null || _b === void 0 ? void 0 : _b.call(_a, prefix);
      }
      /**
       * Parse a qname into its prefix and local name parts.
       *
       * @param name The name to parse
       *
       * @returns
       */
      qname(name) {
        const colon = name.indexOf(":");
        if (colon === -1) {
          return { prefix: "", local: name };
        }
        const local = name.slice(colon + 1);
        const prefix = name.slice(0, colon);
        if (prefix === "" || local === "" || local.includes(":")) {
          this.fail(`malformed name: ${name}.`);
        }
        return { prefix, local };
      }
      processAttribsNS() {
        var _a;
        const { attribList } = this;
        const tag = this.tag;
        {
          const { prefix, local } = this.qname(tag.name);
          tag.prefix = prefix;
          tag.local = local;
          const uri = tag.uri = (_a = this.resolve(prefix)) !== null && _a !== void 0 ? _a : "";
          if (prefix !== "") {
            if (prefix === "xmlns") {
              this.fail('tags may not have "xmlns" as prefix.');
            }
            if (uri === "") {
              this.fail(`unbound namespace prefix: ${JSON.stringify(prefix)}.`);
              tag.uri = prefix;
            }
          }
        }
        if (attribList.length === 0) {
          return;
        }
        const { attributes } = tag;
        const seen = /* @__PURE__ */ new Set();
        for (const attr of attribList) {
          const { name, prefix, local } = attr;
          let uri;
          let eqname;
          if (prefix === "") {
            uri = name === "xmlns" ? XMLNS_NAMESPACE : "";
            eqname = name;
          } else {
            uri = this.resolve(prefix);
            if (uri === void 0) {
              this.fail(`unbound namespace prefix: ${JSON.stringify(prefix)}.`);
              uri = prefix;
            }
            eqname = `{${uri}}${local}`;
          }
          if (seen.has(eqname)) {
            this.fail(`duplicate attribute: ${eqname}.`);
          }
          seen.add(eqname);
          attr.uri = uri;
          attributes[name] = attr;
        }
        this.attribList = [];
      }
      processAttribsPlain() {
        const { attribList } = this;
        const attributes = this.tag.attributes;
        for (const { name, value } of attribList) {
          if (attributes[name] !== void 0) {
            this.fail(`duplicate attribute: ${name}.`);
          }
          attributes[name] = value;
        }
        this.attribList = [];
      }
      /**
       * Handle a complete open tag. This parser code calls this once it has seen
       * the whole tag. This method checks for well-formeness and then emits
       * ``onopentag``.
       */
      openTag() {
        var _a;
        this.processAttribs();
        const { tags } = this;
        const tag = this.tag;
        tag.isSelfClosing = false;
        (_a = this.openTagHandler) === null || _a === void 0 ? void 0 : _a.call(this, tag);
        tags.push(tag);
        this.state = S_TEXT;
        this.name = "";
      }
      /**
       * Handle a complete self-closing tag. This parser code calls this once it has
       * seen the whole tag. This method checks for well-formeness and then emits
       * ``onopentag`` and ``onclosetag``.
       */
      openSelfClosingTag() {
        var _a, _b, _c;
        this.processAttribs();
        const { tags } = this;
        const tag = this.tag;
        tag.isSelfClosing = true;
        (_a = this.openTagHandler) === null || _a === void 0 ? void 0 : _a.call(this, tag);
        (_b = this.closeTagHandler) === null || _b === void 0 ? void 0 : _b.call(this, tag);
        const top = this.tag = (_c = tags[tags.length - 1]) !== null && _c !== void 0 ? _c : null;
        if (top === null) {
          this.closedRoot = true;
        }
        this.state = S_TEXT;
        this.name = "";
      }
      /**
       * Handle a complete close tag. This parser code calls this once it has seen
       * the whole tag. This method checks for well-formeness and then emits
       * ``onclosetag``.
       */
      closeTag() {
        const { tags, name } = this;
        this.state = S_TEXT;
        this.name = "";
        if (name === "") {
          this.fail("weird empty close tag.");
          this.text += "</>";
          return;
        }
        const handler = this.closeTagHandler;
        let l = tags.length;
        while (l-- > 0) {
          const tag = this.tag = tags.pop();
          this.topNS = tag.ns;
          handler === null || handler === void 0 ? void 0 : handler(tag);
          if (tag.name === name) {
            break;
          }
          this.fail("unexpected close tag.");
        }
        if (l === 0) {
          this.closedRoot = true;
        } else if (l < 0) {
          this.fail(`unmatched closing tag: ${name}.`);
          this.text += `</${name}>`;
        }
      }
      /**
       * Resolves an entity. Makes any necessary well-formedness checks.
       *
       * @param entity The entity to resolve.
       *
       * @returns The parsed entity.
       */
      parseEntity(entity) {
        if (entity[0] !== "#") {
          const defined = this.ENTITIES[entity];
          if (defined !== void 0) {
            return defined;
          }
          this.fail(this.isName(entity) ? "undefined entity." : "disallowed character in entity name.");
          return `&${entity};`;
        }
        let num = NaN;
        if (entity[1] === "x" && /^#x[0-9a-f]+$/i.test(entity)) {
          num = parseInt(entity.slice(2), 16);
        } else if (/^#[0-9]+$/.test(entity)) {
          num = parseInt(entity.slice(1), 10);
        }
        if (!this.isChar(num)) {
          this.fail("malformed character entity.");
          return `&${entity};`;
        }
        return String.fromCodePoint(num);
      }
    };
    exports.SaxesParser = SaxesParser2;
  }
});

// packages/contracts/src/errors.ts
var HeifError = class extends Error {
  constructor(code, stage, message, options = {}) {
    super(message, options.cause === void 0 ? void 0 : { cause: options.cause });
    this.code = code;
    this.stage = stage;
    this.recoverable = options.recoverable ?? false;
    this.details = options.details ?? {};
  }
  code;
  stage;
  name = "HeifError";
  recoverable;
  details;
};
function normalizeError(error, stage = "init") {
  if (error instanceof HeifError) return error;
  return new HeifError(
    "INTERNAL_ERROR",
    stage,
    error instanceof Error ? error.message : "Unexpected processing failure",
    { cause: error }
  );
}
function serializeError(error, stage = "init") {
  const normalized = normalizeError(error, stage);
  const details = {};
  for (const [key, value] of Object.entries(normalized.details).slice(0, 24)) {
    if (typeof value === "string") details[key.slice(0, 64)] = value.slice(0, 256);
    else if (typeof value === "boolean" || typeof value === "number" && Number.isFinite(value))
      details[key.slice(0, 64)] = value;
  }
  return {
    code: normalized.code,
    stage: normalized.stage,
    message: normalized.message.slice(0, 1024),
    recoverable: normalized.recoverable,
    details
  };
}
function requireInteger(value, name, min = 1, max = Number.MAX_SAFE_INTEGER) {
  if (!Number.isSafeInteger(value) || value < min || value > max) {
    throw new HeifError("INVALID_INPUT", "inspect", `${name} must be an integer between ${min} and ${max}`);
  }
  return value;
}
function throwIfAborted(signal) {
  if (signal?.aborted) {
    if (signal.reason instanceof HeifError) throw signal.reason;
    throw new HeifError("CANCELLED", "queue", "Operation was cancelled");
  }
}

// packages/contracts/src/input.ts
async function snapshotInput(input, maxBytes, signal) {
  requireInteger(maxBytes, "maxInputBytes");
  throwIfAborted(signal);
  let bytes;
  if (typeof Blob !== "undefined" && input instanceof Blob) {
    if (input.size > maxBytes)
      throw new HeifError("INPUT_TOO_LARGE", "inspect", "Input exceeds the configured byte limit");
    bytes = new Uint8Array(await input.arrayBuffer());
  } else if (input instanceof ArrayBuffer || input instanceof Uint8Array) {
    const view = input instanceof Uint8Array ? input : new Uint8Array(input);
    if (!(view.buffer instanceof ArrayBuffer))
      throw new HeifError("INVALID_INPUT", "inspect", "Shared memory inputs are not supported");
    if (view.byteLength > maxBytes)
      throw new HeifError("INPUT_TOO_LARGE", "inspect", "Input exceeds the configured byte limit");
    bytes = new Uint8Array(view);
  } else {
    throw new HeifError("INVALID_INPUT", "inspect", "Expected a Blob, ArrayBuffer, or Uint8Array");
  }
  throwIfAborted(signal);
  if (bytes.byteLength === 0)
    throw new HeifError("INVALID_INPUT", "inspect", "Input is empty or its buffer has been detached");
  return bytes;
}

// packages/contracts/src/pixels.ts
function validatePlane(plane) {
  const ints = [plane.width, plane.height, plane.channels, plane.rowStrideBytes, plane.validBits];
  const rowBytes = plane.width * plane.channels * (plane.storageBits / 8);
  const required = (plane.height - 1) * plane.rowStrideBytes + rowBytes;
  if (ints.some((value) => !Number.isSafeInteger(value) || value <= 0) || plane.storageBits !== 8 && plane.storageBits !== 16 || plane.validBits > plane.storageBits || plane.channels > 4 || !Number.isSafeInteger(required) || plane.rowStrideBytes < rowBytes || plane.bytes.byteLength < required) {
    throw new HeifError("DECODE_FAILED", "decode", "Invalid decoded plane dimensions, stride, or precision");
  }
}

// packages/codec-hevc/assets/codec.mjs
async function Module(moduleArg = {}) {
  var moduleRtn;
  var Module2 = moduleArg;
  var ENVIRONMENT_IS_WEB = typeof window == "object";
  var ENVIRONMENT_IS_WORKER = typeof WorkerGlobalScope != "undefined";
  var ENVIRONMENT_IS_NODE = typeof process == "object" && process.versions?.node && process.type != "renderer";
  if (ENVIRONMENT_IS_NODE) {
    const { createRequire } = await import("module");
    var require2 = createRequire(import.meta.url);
  }
  var arguments_ = [];
  var thisProgram = "./this.program";
  var quit_ = (status, toThrow) => {
    throw toThrow;
  };
  var _scriptName = import.meta.url;
  var scriptDirectory = "";
  function locateFile(path) {
    if (Module2["locateFile"]) {
      return Module2["locateFile"](path, scriptDirectory);
    }
    return scriptDirectory + path;
  }
  var readAsync, readBinary;
  if (ENVIRONMENT_IS_NODE) {
    var fs = require2("fs");
    if (_scriptName.startsWith("file:")) {
      scriptDirectory = require2("path").dirname(require2("url").fileURLToPath(_scriptName)) + "/";
    }
    readBinary = (filename) => {
      filename = isFileURI(filename) ? new URL(filename) : filename;
      var ret = fs.readFileSync(filename);
      return ret;
    };
    readAsync = async (filename, binary = true) => {
      filename = isFileURI(filename) ? new URL(filename) : filename;
      var ret = fs.readFileSync(filename, binary ? void 0 : "utf8");
      return ret;
    };
    if (process.argv.length > 1) {
      thisProgram = process.argv[1].replace(/\\/g, "/");
    }
    arguments_ = process.argv.slice(2);
    quit_ = (status, toThrow) => {
      process.exitCode = status;
      throw toThrow;
    };
  } else if (ENVIRONMENT_IS_WEB || ENVIRONMENT_IS_WORKER) {
    try {
      scriptDirectory = new URL(".", _scriptName).href;
    } catch {
    }
    {
      if (ENVIRONMENT_IS_WORKER) {
        readBinary = (url) => {
          var xhr = new XMLHttpRequest();
          xhr.open("GET", url, false);
          xhr.responseType = "arraybuffer";
          xhr.send(null);
          return new Uint8Array(xhr.response);
        };
      }
      readAsync = async (url) => {
        var response = await fetch(url, { credentials: "same-origin" });
        if (response.ok) {
          return response.arrayBuffer();
        }
        throw new Error(response.status + " : " + response.url);
      };
    }
  } else {
  }
  var out = console.log.bind(console);
  var err = console.error.bind(console);
  var wasmBinary;
  var ABORT = false;
  var EXITSTATUS;
  var isFileURI = (filename) => filename.startsWith("file://");
  var readyPromiseResolve, readyPromiseReject;
  var wasmMemory;
  var HEAP8, HEAPU8, HEAP16, HEAPU16, HEAP32, HEAPU32, HEAPF32, HEAPF64;
  var HEAP64, HEAPU64;
  var runtimeInitialized = false;
  function updateMemoryViews() {
    var b = wasmMemory.buffer;
    HEAP8 = new Int8Array(b);
    HEAP16 = new Int16Array(b);
    Module2["HEAPU8"] = HEAPU8 = new Uint8Array(b);
    HEAPU16 = new Uint16Array(b);
    HEAP32 = new Int32Array(b);
    Module2["HEAPU32"] = HEAPU32 = new Uint32Array(b);
    Module2["HEAPF32"] = HEAPF32 = new Float32Array(b);
    HEAPF64 = new Float64Array(b);
    HEAP64 = new BigInt64Array(b);
    HEAPU64 = new BigUint64Array(b);
  }
  function preRun() {
    if (Module2["preRun"]) {
      if (typeof Module2["preRun"] == "function") Module2["preRun"] = [Module2["preRun"]];
      while (Module2["preRun"].length) {
        addOnPreRun(Module2["preRun"].shift());
      }
    }
    callRuntimeCallbacks(onPreRuns);
  }
  function initRuntime() {
    runtimeInitialized = true;
    wasmExports["Y"]();
  }
  function postRun() {
    if (Module2["postRun"]) {
      if (typeof Module2["postRun"] == "function") Module2["postRun"] = [Module2["postRun"]];
      while (Module2["postRun"].length) {
        addOnPostRun(Module2["postRun"].shift());
      }
    }
    callRuntimeCallbacks(onPostRuns);
  }
  function abort(what) {
    Module2["onAbort"]?.(what);
    what = "Aborted(" + what + ")";
    err(what);
    ABORT = true;
    what += ". Build with -sASSERTIONS for more info.";
    var e = new WebAssembly.RuntimeError(what);
    readyPromiseReject?.(e);
    throw e;
  }
  var wasmBinaryFile;
  function findWasmBinary() {
    if (Module2["locateFile"]) {
      return locateFile("codec.wasm");
    }
    return new URL("codec.wasm", import.meta.url).href;
  }
  function getBinarySync(file) {
    if (file == wasmBinaryFile && wasmBinary) {
      return new Uint8Array(wasmBinary);
    }
    if (readBinary) {
      return readBinary(file);
    }
    throw "both async and sync fetching of the wasm failed";
  }
  async function getWasmBinary(binaryFile) {
    if (!wasmBinary) {
      try {
        var response = await readAsync(binaryFile);
        return new Uint8Array(response);
      } catch {
      }
    }
    return getBinarySync(binaryFile);
  }
  async function instantiateArrayBuffer(binaryFile, imports) {
    try {
      var binary = await getWasmBinary(binaryFile);
      var instance = await WebAssembly.instantiate(binary, imports);
      return instance;
    } catch (reason) {
      err(`failed to asynchronously prepare wasm: ${reason}`);
      abort(reason);
    }
  }
  async function instantiateAsync(binary, binaryFile, imports) {
    if (!binary && !ENVIRONMENT_IS_NODE) {
      try {
        var response = fetch(binaryFile, { credentials: "same-origin" });
        var instantiationResult = await WebAssembly.instantiateStreaming(response, imports);
        return instantiationResult;
      } catch (reason) {
        err(`wasm streaming compile failed: ${reason}`);
        err("falling back to ArrayBuffer instantiation");
      }
    }
    return instantiateArrayBuffer(binaryFile, imports);
  }
  function getWasmImports() {
    return { a: wasmImports };
  }
  async function createWasm() {
    function receiveInstance(instance, module) {
      wasmExports = instance.exports;
      wasmMemory = wasmExports["X"];
      updateMemoryViews();
      wasmTable = wasmExports["qa"];
      assignWasmExports(wasmExports);
      return wasmExports;
    }
    function receiveInstantiationResult(result2) {
      return receiveInstance(result2["instance"]);
    }
    var info = getWasmImports();
    if (Module2["instantiateWasm"]) {
      return new Promise((resolve, reject) => {
        Module2["instantiateWasm"](info, (mod, inst) => {
          resolve(receiveInstance(mod, inst));
        });
      });
    }
    wasmBinaryFile ??= findWasmBinary();
    var result = await instantiateAsync(wasmBinary, wasmBinaryFile, info);
    var exports = receiveInstantiationResult(result);
    return exports;
  }
  class ExitStatus {
    name = "ExitStatus";
    constructor(status) {
      this.message = `Program terminated with exit(${status})`;
      this.status = status;
    }
  }
  var callRuntimeCallbacks = (callbacks) => {
    while (callbacks.length > 0) {
      callbacks.shift()(Module2);
    }
  };
  var onPostRuns = [];
  var addOnPostRun = (cb) => onPostRuns.push(cb);
  var onPreRuns = [];
  var addOnPreRun = (cb) => onPreRuns.push(cb);
  var noExitRuntime = true;
  var stackRestore = (val) => __emscripten_stack_restore(val);
  var stackSave = () => _emscripten_stack_get_current();
  var UTF8Decoder = typeof TextDecoder != "undefined" ? new TextDecoder() : void 0;
  var findStringEnd = (heapOrArray, idx, maxBytesToRead, ignoreNul) => {
    var maxIdx = idx + maxBytesToRead;
    if (ignoreNul) return maxIdx;
    while (heapOrArray[idx] && !(idx >= maxIdx)) ++idx;
    return idx;
  };
  var UTF8ArrayToString = (heapOrArray, idx = 0, maxBytesToRead, ignoreNul) => {
    var endPtr = findStringEnd(heapOrArray, idx, maxBytesToRead, ignoreNul);
    if (endPtr - idx > 16 && heapOrArray.buffer && UTF8Decoder) {
      return UTF8Decoder.decode(heapOrArray.subarray(idx, endPtr));
    }
    var str = "";
    while (idx < endPtr) {
      var u0 = heapOrArray[idx++];
      if (!(u0 & 128)) {
        str += String.fromCharCode(u0);
        continue;
      }
      var u1 = heapOrArray[idx++] & 63;
      if ((u0 & 224) == 192) {
        str += String.fromCharCode((u0 & 31) << 6 | u1);
        continue;
      }
      var u2 = heapOrArray[idx++] & 63;
      if ((u0 & 240) == 224) {
        u0 = (u0 & 15) << 12 | u1 << 6 | u2;
      } else {
        u0 = (u0 & 7) << 18 | u1 << 12 | u2 << 6 | heapOrArray[idx++] & 63;
      }
      if (u0 < 65536) {
        str += String.fromCharCode(u0);
      } else {
        var ch = u0 - 65536;
        str += String.fromCharCode(55296 | ch >> 10, 56320 | ch & 1023);
      }
    }
    return str;
  };
  var UTF8ToString = (ptr, maxBytesToRead, ignoreNul) => ptr ? UTF8ArrayToString(HEAPU8, ptr, maxBytesToRead, ignoreNul) : "";
  var ___assert_fail = (condition, filename, line, func) => abort(`Assertion failed: ${UTF8ToString(condition)}, at: ` + [filename ? UTF8ToString(filename) : "unknown filename", line, func ? UTF8ToString(func) : "unknown function"]);
  class ExceptionInfo {
    constructor(excPtr) {
      this.excPtr = excPtr;
      this.ptr = excPtr - 24;
    }
    set_type(type) {
      HEAPU32[this.ptr + 4 >> 2] = type;
    }
    get_type() {
      return HEAPU32[this.ptr + 4 >> 2];
    }
    set_destructor(destructor) {
      HEAPU32[this.ptr + 8 >> 2] = destructor;
    }
    get_destructor() {
      return HEAPU32[this.ptr + 8 >> 2];
    }
    set_caught(caught) {
      caught = caught ? 1 : 0;
      HEAP8[this.ptr + 12] = caught;
    }
    get_caught() {
      return HEAP8[this.ptr + 12] != 0;
    }
    set_rethrown(rethrown) {
      rethrown = rethrown ? 1 : 0;
      HEAP8[this.ptr + 13] = rethrown;
    }
    get_rethrown() {
      return HEAP8[this.ptr + 13] != 0;
    }
    init(type, destructor) {
      this.set_adjusted_ptr(0);
      this.set_type(type);
      this.set_destructor(destructor);
    }
    set_adjusted_ptr(adjustedPtr) {
      HEAPU32[this.ptr + 16 >> 2] = adjustedPtr;
    }
    get_adjusted_ptr() {
      return HEAPU32[this.ptr + 16 >> 2];
    }
  }
  var exceptionLast = 0;
  var uncaughtExceptionCount = 0;
  var ___cxa_throw = (ptr, type, destructor) => {
    var info = new ExceptionInfo(ptr);
    info.init(type, destructor);
    exceptionLast = ptr;
    uncaughtExceptionCount++;
    throw exceptionLast;
  };
  var SYSCALLS = { varargs: void 0, getStr(ptr) {
    var ret = UTF8ToString(ptr);
    return ret;
  } };
  function ___syscall_fcntl64(fd, cmd, varargs) {
    SYSCALLS.varargs = varargs;
    return 0;
  }
  function ___syscall_ioctl(fd, op, varargs) {
    SYSCALLS.varargs = varargs;
    return 0;
  }
  function ___syscall_openat(dirfd, path, flags, varargs) {
    SYSCALLS.varargs = varargs;
  }
  var ___syscall_rmdir = (path) => {
  };
  var ___syscall_unlinkat = (dirfd, path, flags) => {
  };
  var __abort_js = () => abort("");
  var structRegistrations = {};
  var runDestructors = (destructors) => {
    while (destructors.length) {
      var ptr = destructors.pop();
      var del = destructors.pop();
      del(ptr);
    }
  };
  function readPointer(pointer) {
    return this.fromWireType(HEAPU32[pointer >> 2]);
  }
  var awaitingDependencies = {};
  var registeredTypes = {};
  var typeDependencies = {};
  var InternalError = class InternalError extends Error {
    constructor(message) {
      super(message);
      this.name = "InternalError";
    }
  };
  var throwInternalError = (message) => {
    throw new InternalError(message);
  };
  var whenDependentTypesAreResolved = (myTypes, dependentTypes, getTypeConverters) => {
    myTypes.forEach((type) => typeDependencies[type] = dependentTypes);
    function onComplete(typeConverters2) {
      var myTypeConverters = getTypeConverters(typeConverters2);
      if (myTypeConverters.length !== myTypes.length) {
        throwInternalError("Mismatched type converter count");
      }
      for (var i = 0; i < myTypes.length; ++i) {
        registerType(myTypes[i], myTypeConverters[i]);
      }
    }
    var typeConverters = new Array(dependentTypes.length);
    var unregisteredTypes = [];
    var registered = 0;
    dependentTypes.forEach((dt, i) => {
      if (registeredTypes.hasOwnProperty(dt)) {
        typeConverters[i] = registeredTypes[dt];
      } else {
        unregisteredTypes.push(dt);
        if (!awaitingDependencies.hasOwnProperty(dt)) {
          awaitingDependencies[dt] = [];
        }
        awaitingDependencies[dt].push(() => {
          typeConverters[i] = registeredTypes[dt];
          ++registered;
          if (registered === unregisteredTypes.length) {
            onComplete(typeConverters);
          }
        });
      }
    });
    if (0 === unregisteredTypes.length) {
      onComplete(typeConverters);
    }
  };
  var __embind_finalize_value_object = (structType) => {
    var reg = structRegistrations[structType];
    delete structRegistrations[structType];
    var rawConstructor = reg.rawConstructor;
    var rawDestructor = reg.rawDestructor;
    var fieldRecords = reg.fields;
    var fieldTypes = fieldRecords.map((field) => field.getterReturnType).concat(fieldRecords.map((field) => field.setterArgumentType));
    whenDependentTypesAreResolved([structType], fieldTypes, (fieldTypes2) => {
      var fields = {};
      fieldRecords.forEach((field, i) => {
        var fieldName = field.fieldName;
        var getterReturnType = fieldTypes2[i];
        var optional = fieldTypes2[i].optional;
        var getter = field.getter;
        var getterContext = field.getterContext;
        var setterArgumentType = fieldTypes2[i + fieldRecords.length];
        var setter = field.setter;
        var setterContext = field.setterContext;
        fields[fieldName] = { read: (ptr) => getterReturnType.fromWireType(getter(getterContext, ptr)), write: (ptr, o) => {
          var destructors = [];
          setter(setterContext, ptr, setterArgumentType.toWireType(destructors, o));
          runDestructors(destructors);
        }, optional };
      });
      return [{ name: reg.name, fromWireType: (ptr) => {
        var rv = {};
        for (var i in fields) {
          rv[i] = fields[i].read(ptr);
        }
        rawDestructor(ptr);
        return rv;
      }, toWireType: (destructors, o) => {
        for (var fieldName in fields) {
          if (!(fieldName in o) && !fields[fieldName].optional) {
            throw new TypeError(`Missing field: "${fieldName}"`);
          }
        }
        var ptr = rawConstructor();
        for (fieldName in fields) {
          fields[fieldName].write(ptr, o[fieldName]);
        }
        if (destructors !== null) {
          destructors.push(rawDestructor, ptr);
        }
        return ptr;
      }, readValueFromPointer: readPointer, destructorFunction: rawDestructor }];
    });
  };
  var AsciiToString = (ptr) => {
    var str = "";
    while (1) {
      var ch = HEAPU8[ptr++];
      if (!ch) return str;
      str += String.fromCharCode(ch);
    }
  };
  var BindingError = class BindingError extends Error {
    constructor(message) {
      super(message);
      this.name = "BindingError";
    }
  };
  var throwBindingError = (message) => {
    throw new BindingError(message);
  };
  function sharedRegisterType(rawType, registeredInstance, options = {}) {
    var name = registeredInstance.name;
    if (!rawType) {
      throwBindingError(`type "${name}" must have a positive integer typeid pointer`);
    }
    if (registeredTypes.hasOwnProperty(rawType)) {
      if (options.ignoreDuplicateRegistrations) {
        return;
      } else {
        throwBindingError(`Cannot register type '${name}' twice`);
      }
    }
    registeredTypes[rawType] = registeredInstance;
    delete typeDependencies[rawType];
    if (awaitingDependencies.hasOwnProperty(rawType)) {
      var callbacks = awaitingDependencies[rawType];
      delete awaitingDependencies[rawType];
      callbacks.forEach((cb) => cb());
    }
  }
  function registerType(rawType, registeredInstance, options = {}) {
    return sharedRegisterType(rawType, registeredInstance, options);
  }
  var integerReadValueFromPointer = (name, width, signed) => {
    switch (width) {
      case 1:
        return signed ? (pointer) => HEAP8[pointer] : (pointer) => HEAPU8[pointer];
      case 2:
        return signed ? (pointer) => HEAP16[pointer >> 1] : (pointer) => HEAPU16[pointer >> 1];
      case 4:
        return signed ? (pointer) => HEAP32[pointer >> 2] : (pointer) => HEAPU32[pointer >> 2];
      case 8:
        return signed ? (pointer) => HEAP64[pointer >> 3] : (pointer) => HEAPU64[pointer >> 3];
      default:
        throw new TypeError(`invalid integer width (${width}): ${name}`);
    }
  };
  var __embind_register_bigint = (primitiveType, name, size, minRange, maxRange) => {
    name = AsciiToString(name);
    const isUnsignedType = minRange === 0n;
    let fromWireType = (value) => value;
    if (isUnsignedType) {
      const bitSize = size * 8;
      fromWireType = (value) => BigInt.asUintN(bitSize, value);
      maxRange = fromWireType(maxRange);
    }
    registerType(primitiveType, { name, fromWireType, toWireType: (destructors, value) => {
      if (typeof value == "number") {
        value = BigInt(value);
      }
      return value;
    }, readValueFromPointer: integerReadValueFromPointer(name, size, !isUnsignedType), destructorFunction: null });
  };
  var __embind_register_bool = (rawType, name, trueValue, falseValue) => {
    name = AsciiToString(name);
    registerType(rawType, { name, fromWireType: function(wt) {
      return !!wt;
    }, toWireType: function(destructors, o) {
      return o ? trueValue : falseValue;
    }, readValueFromPointer: function(pointer) {
      return this.fromWireType(HEAPU8[pointer]);
    }, destructorFunction: null });
  };
  var shallowCopyInternalPointer = (o) => ({ count: o.count, deleteScheduled: o.deleteScheduled, preservePointerOnDelete: o.preservePointerOnDelete, ptr: o.ptr, ptrType: o.ptrType, smartPtr: o.smartPtr, smartPtrType: o.smartPtrType });
  var throwInstanceAlreadyDeleted = (obj) => {
    function getInstanceTypeName(handle) {
      return handle.$$.ptrType.registeredClass.name;
    }
    throwBindingError(getInstanceTypeName(obj) + " instance already deleted");
  };
  var finalizationRegistry = false;
  var detachFinalizer = (handle) => {
  };
  var runDestructor = ($$) => {
    if ($$.smartPtr) {
      $$.smartPtrType.rawDestructor($$.smartPtr);
    } else {
      $$.ptrType.registeredClass.rawDestructor($$.ptr);
    }
  };
  var releaseClassHandle = ($$) => {
    $$.count.value -= 1;
    var toDelete = 0 === $$.count.value;
    if (toDelete) {
      runDestructor($$);
    }
  };
  var attachFinalizer = (handle) => {
    if ("undefined" === typeof FinalizationRegistry) {
      attachFinalizer = (handle2) => handle2;
      return handle;
    }
    finalizationRegistry = new FinalizationRegistry((info) => {
      releaseClassHandle(info.$$);
    });
    attachFinalizer = (handle2) => {
      var $$ = handle2.$$;
      var hasSmartPtr = !!$$.smartPtr;
      if (hasSmartPtr) {
        var info = { $$ };
        finalizationRegistry.register(handle2, info, handle2);
      }
      return handle2;
    };
    detachFinalizer = (handle2) => finalizationRegistry.unregister(handle2);
    return attachFinalizer(handle);
  };
  var deletionQueue = [];
  var flushPendingDeletes = () => {
    while (deletionQueue.length) {
      var obj = deletionQueue.pop();
      obj.$$.deleteScheduled = false;
      obj["delete"]();
    }
  };
  var delayFunction;
  var init_ClassHandle = () => {
    let proto = ClassHandle.prototype;
    Object.assign(proto, { isAliasOf(other) {
      if (!(this instanceof ClassHandle)) {
        return false;
      }
      if (!(other instanceof ClassHandle)) {
        return false;
      }
      var leftClass = this.$$.ptrType.registeredClass;
      var left = this.$$.ptr;
      other.$$ = other.$$;
      var rightClass = other.$$.ptrType.registeredClass;
      var right = other.$$.ptr;
      while (leftClass.baseClass) {
        left = leftClass.upcast(left);
        leftClass = leftClass.baseClass;
      }
      while (rightClass.baseClass) {
        right = rightClass.upcast(right);
        rightClass = rightClass.baseClass;
      }
      return leftClass === rightClass && left === right;
    }, clone() {
      if (!this.$$.ptr) {
        throwInstanceAlreadyDeleted(this);
      }
      if (this.$$.preservePointerOnDelete) {
        this.$$.count.value += 1;
        return this;
      } else {
        var clone = attachFinalizer(Object.create(Object.getPrototypeOf(this), { $$: { value: shallowCopyInternalPointer(this.$$) } }));
        clone.$$.count.value += 1;
        clone.$$.deleteScheduled = false;
        return clone;
      }
    }, delete() {
      if (!this.$$.ptr) {
        throwInstanceAlreadyDeleted(this);
      }
      if (this.$$.deleteScheduled && !this.$$.preservePointerOnDelete) {
        throwBindingError("Object already scheduled for deletion");
      }
      detachFinalizer(this);
      releaseClassHandle(this.$$);
      if (!this.$$.preservePointerOnDelete) {
        this.$$.smartPtr = void 0;
        this.$$.ptr = void 0;
      }
    }, isDeleted() {
      return !this.$$.ptr;
    }, deleteLater() {
      if (!this.$$.ptr) {
        throwInstanceAlreadyDeleted(this);
      }
      if (this.$$.deleteScheduled && !this.$$.preservePointerOnDelete) {
        throwBindingError("Object already scheduled for deletion");
      }
      deletionQueue.push(this);
      if (deletionQueue.length === 1 && delayFunction) {
        delayFunction(flushPendingDeletes);
      }
      this.$$.deleteScheduled = true;
      return this;
    } });
    const symbolDispose = Symbol.dispose;
    if (symbolDispose) {
      proto[symbolDispose] = proto["delete"];
    }
  };
  function ClassHandle() {
  }
  var createNamedFunction = (name, func) => Object.defineProperty(func, "name", { value: name });
  var registeredPointers = {};
  var ensureOverloadTable = (proto, methodName, humanName) => {
    if (void 0 === proto[methodName].overloadTable) {
      var prevFunc = proto[methodName];
      proto[methodName] = function(...args) {
        if (!proto[methodName].overloadTable.hasOwnProperty(args.length)) {
          throwBindingError(`Function '${humanName}' called with an invalid number of arguments (${args.length}) - expects one of (${proto[methodName].overloadTable})!`);
        }
        return proto[methodName].overloadTable[args.length].apply(this, args);
      };
      proto[methodName].overloadTable = [];
      proto[methodName].overloadTable[prevFunc.argCount] = prevFunc;
    }
  };
  var exposePublicSymbol = (name, value, numArguments) => {
    if (Module2.hasOwnProperty(name)) {
      if (void 0 === numArguments || void 0 !== Module2[name].overloadTable && void 0 !== Module2[name].overloadTable[numArguments]) {
        throwBindingError(`Cannot register public name '${name}' twice`);
      }
      ensureOverloadTable(Module2, name, name);
      if (Module2[name].overloadTable.hasOwnProperty(numArguments)) {
        throwBindingError(`Cannot register multiple overloads of a function with the same number of arguments (${numArguments})!`);
      }
      Module2[name].overloadTable[numArguments] = value;
    } else {
      Module2[name] = value;
      Module2[name].argCount = numArguments;
    }
  };
  var char_0 = 48;
  var char_9 = 57;
  var makeLegalFunctionName = (name) => {
    name = name.replace(/[^a-zA-Z0-9_]/g, "$");
    var f = name.charCodeAt(0);
    if (f >= char_0 && f <= char_9) {
      return `_${name}`;
    }
    return name;
  };
  function RegisteredClass(name, constructor, instancePrototype, rawDestructor, baseClass, getActualType, upcast, downcast) {
    this.name = name;
    this.constructor = constructor;
    this.instancePrototype = instancePrototype;
    this.rawDestructor = rawDestructor;
    this.baseClass = baseClass;
    this.getActualType = getActualType;
    this.upcast = upcast;
    this.downcast = downcast;
    this.pureVirtualFunctions = [];
  }
  var upcastPointer = (ptr, ptrClass, desiredClass) => {
    while (ptrClass !== desiredClass) {
      if (!ptrClass.upcast) {
        throwBindingError(`Expected null or instance of ${desiredClass.name}, got an instance of ${ptrClass.name}`);
      }
      ptr = ptrClass.upcast(ptr);
      ptrClass = ptrClass.baseClass;
    }
    return ptr;
  };
  var embindRepr = (v) => {
    if (v === null) {
      return "null";
    }
    var t = typeof v;
    if (t === "object" || t === "array" || t === "function") {
      return v.toString();
    } else {
      return "" + v;
    }
  };
  function constNoSmartPtrRawPointerToWireType(destructors, handle) {
    if (handle === null) {
      if (this.isReference) {
        throwBindingError(`null is not a valid ${this.name}`);
      }
      return 0;
    }
    if (!handle.$$) {
      throwBindingError(`Cannot pass "${embindRepr(handle)}" as a ${this.name}`);
    }
    if (!handle.$$.ptr) {
      throwBindingError(`Cannot pass deleted object as a pointer of type ${this.name}`);
    }
    var handleClass = handle.$$.ptrType.registeredClass;
    var ptr = upcastPointer(handle.$$.ptr, handleClass, this.registeredClass);
    return ptr;
  }
  function genericPointerToWireType(destructors, handle) {
    var ptr;
    if (handle === null) {
      if (this.isReference) {
        throwBindingError(`null is not a valid ${this.name}`);
      }
      if (this.isSmartPointer) {
        ptr = this.rawConstructor();
        if (destructors !== null) {
          destructors.push(this.rawDestructor, ptr);
        }
        return ptr;
      } else {
        return 0;
      }
    }
    if (!handle || !handle.$$) {
      throwBindingError(`Cannot pass "${embindRepr(handle)}" as a ${this.name}`);
    }
    if (!handle.$$.ptr) {
      throwBindingError(`Cannot pass deleted object as a pointer of type ${this.name}`);
    }
    if (!this.isConst && handle.$$.ptrType.isConst) {
      throwBindingError(`Cannot convert argument of type ${handle.$$.smartPtrType ? handle.$$.smartPtrType.name : handle.$$.ptrType.name} to parameter type ${this.name}`);
    }
    var handleClass = handle.$$.ptrType.registeredClass;
    ptr = upcastPointer(handle.$$.ptr, handleClass, this.registeredClass);
    if (this.isSmartPointer) {
      if (void 0 === handle.$$.smartPtr) {
        throwBindingError("Passing raw pointer to smart pointer is illegal");
      }
      switch (this.sharingPolicy) {
        case 0:
          if (handle.$$.smartPtrType === this) {
            ptr = handle.$$.smartPtr;
          } else {
            throwBindingError(`Cannot convert argument of type ${handle.$$.smartPtrType ? handle.$$.smartPtrType.name : handle.$$.ptrType.name} to parameter type ${this.name}`);
          }
          break;
        case 1:
          ptr = handle.$$.smartPtr;
          break;
        case 2:
          if (handle.$$.smartPtrType === this) {
            ptr = handle.$$.smartPtr;
          } else {
            var clonedHandle = handle["clone"]();
            ptr = this.rawShare(ptr, Emval.toHandle(() => clonedHandle["delete"]()));
            if (destructors !== null) {
              destructors.push(this.rawDestructor, ptr);
            }
          }
          break;
        default:
          throwBindingError("Unsupporting sharing policy");
      }
    }
    return ptr;
  }
  function nonConstNoSmartPtrRawPointerToWireType(destructors, handle) {
    if (handle === null) {
      if (this.isReference) {
        throwBindingError(`null is not a valid ${this.name}`);
      }
      return 0;
    }
    if (!handle.$$) {
      throwBindingError(`Cannot pass "${embindRepr(handle)}" as a ${this.name}`);
    }
    if (!handle.$$.ptr) {
      throwBindingError(`Cannot pass deleted object as a pointer of type ${this.name}`);
    }
    if (handle.$$.ptrType.isConst) {
      throwBindingError(`Cannot convert argument of type ${handle.$$.ptrType.name} to parameter type ${this.name}`);
    }
    var handleClass = handle.$$.ptrType.registeredClass;
    var ptr = upcastPointer(handle.$$.ptr, handleClass, this.registeredClass);
    return ptr;
  }
  var downcastPointer = (ptr, ptrClass, desiredClass) => {
    if (ptrClass === desiredClass) {
      return ptr;
    }
    if (void 0 === desiredClass.baseClass) {
      return null;
    }
    var rv = downcastPointer(ptr, ptrClass, desiredClass.baseClass);
    if (rv === null) {
      return null;
    }
    return desiredClass.downcast(rv);
  };
  var registeredInstances = {};
  var getBasestPointer = (class_, ptr) => {
    if (ptr === void 0) {
      throwBindingError("ptr should not be undefined");
    }
    while (class_.baseClass) {
      ptr = class_.upcast(ptr);
      class_ = class_.baseClass;
    }
    return ptr;
  };
  var getInheritedInstance = (class_, ptr) => {
    ptr = getBasestPointer(class_, ptr);
    return registeredInstances[ptr];
  };
  var makeClassHandle = (prototype, record) => {
    if (!record.ptrType || !record.ptr) {
      throwInternalError("makeClassHandle requires ptr and ptrType");
    }
    var hasSmartPtrType = !!record.smartPtrType;
    var hasSmartPtr = !!record.smartPtr;
    if (hasSmartPtrType !== hasSmartPtr) {
      throwInternalError("Both smartPtrType and smartPtr must be specified");
    }
    record.count = { value: 1 };
    return attachFinalizer(Object.create(prototype, { $$: { value: record, writable: true } }));
  };
  function RegisteredPointer_fromWireType(ptr) {
    var rawPointer = this.getPointee(ptr);
    if (!rawPointer) {
      this.destructor(ptr);
      return null;
    }
    var registeredInstance = getInheritedInstance(this.registeredClass, rawPointer);
    if (void 0 !== registeredInstance) {
      if (0 === registeredInstance.$$.count.value) {
        registeredInstance.$$.ptr = rawPointer;
        registeredInstance.$$.smartPtr = ptr;
        return registeredInstance["clone"]();
      } else {
        var rv = registeredInstance["clone"]();
        this.destructor(ptr);
        return rv;
      }
    }
    function makeDefaultHandle() {
      if (this.isSmartPointer) {
        return makeClassHandle(this.registeredClass.instancePrototype, { ptrType: this.pointeeType, ptr: rawPointer, smartPtrType: this, smartPtr: ptr });
      } else {
        return makeClassHandle(this.registeredClass.instancePrototype, { ptrType: this, ptr });
      }
    }
    var actualType = this.registeredClass.getActualType(rawPointer);
    var registeredPointerRecord = registeredPointers[actualType];
    if (!registeredPointerRecord) {
      return makeDefaultHandle.call(this);
    }
    var toType;
    if (this.isConst) {
      toType = registeredPointerRecord.constPointerType;
    } else {
      toType = registeredPointerRecord.pointerType;
    }
    var dp = downcastPointer(rawPointer, this.registeredClass, toType.registeredClass);
    if (dp === null) {
      return makeDefaultHandle.call(this);
    }
    if (this.isSmartPointer) {
      return makeClassHandle(toType.registeredClass.instancePrototype, { ptrType: toType, ptr: dp, smartPtrType: this, smartPtr: ptr });
    } else {
      return makeClassHandle(toType.registeredClass.instancePrototype, { ptrType: toType, ptr: dp });
    }
  }
  var init_RegisteredPointer = () => {
    Object.assign(RegisteredPointer.prototype, { getPointee(ptr) {
      if (this.rawGetPointee) {
        ptr = this.rawGetPointee(ptr);
      }
      return ptr;
    }, destructor(ptr) {
      this.rawDestructor?.(ptr);
    }, readValueFromPointer: readPointer, fromWireType: RegisteredPointer_fromWireType });
  };
  function RegisteredPointer(name, registeredClass, isReference, isConst, isSmartPointer, pointeeType, sharingPolicy, rawGetPointee, rawConstructor, rawShare, rawDestructor) {
    this.name = name;
    this.registeredClass = registeredClass;
    this.isReference = isReference;
    this.isConst = isConst;
    this.isSmartPointer = isSmartPointer;
    this.pointeeType = pointeeType;
    this.sharingPolicy = sharingPolicy;
    this.rawGetPointee = rawGetPointee;
    this.rawConstructor = rawConstructor;
    this.rawShare = rawShare;
    this.rawDestructor = rawDestructor;
    if (!isSmartPointer && registeredClass.baseClass === void 0) {
      if (isConst) {
        this.toWireType = constNoSmartPtrRawPointerToWireType;
        this.destructorFunction = null;
      } else {
        this.toWireType = nonConstNoSmartPtrRawPointerToWireType;
        this.destructorFunction = null;
      }
    } else {
      this.toWireType = genericPointerToWireType;
    }
  }
  var replacePublicSymbol = (name, value, numArguments) => {
    if (!Module2.hasOwnProperty(name)) {
      throwInternalError("Replacing nonexistent public symbol");
    }
    if (void 0 !== Module2[name].overloadTable && void 0 !== numArguments) {
      Module2[name].overloadTable[numArguments] = value;
    } else {
      Module2[name] = value;
      Module2[name].argCount = numArguments;
    }
  };
  var wasmTableMirror = [];
  var wasmTable;
  var getWasmTableEntry = (funcPtr) => {
    var func = wasmTableMirror[funcPtr];
    if (!func) {
      wasmTableMirror[funcPtr] = func = wasmTable.get(funcPtr);
    }
    return func;
  };
  var embind__requireFunction = (signature, rawFunction, isAsync = false) => {
    signature = AsciiToString(signature);
    function makeDynCaller() {
      var rtn = getWasmTableEntry(rawFunction);
      return rtn;
    }
    var fp = makeDynCaller();
    if (typeof fp != "function") {
      throwBindingError(`unknown function pointer with signature ${signature}: ${rawFunction}`);
    }
    return fp;
  };
  class UnboundTypeError extends Error {
  }
  var getTypeName = (type) => {
    var ptr = ___getTypeName(type);
    var rv = AsciiToString(ptr);
    _free(ptr);
    return rv;
  };
  var throwUnboundTypeError = (message, types) => {
    var unboundTypes = [];
    var seen = {};
    function visit(type) {
      if (seen[type]) {
        return;
      }
      if (registeredTypes[type]) {
        return;
      }
      if (typeDependencies[type]) {
        typeDependencies[type].forEach(visit);
        return;
      }
      unboundTypes.push(type);
      seen[type] = true;
    }
    types.forEach(visit);
    throw new UnboundTypeError(`${message}: ` + unboundTypes.map(getTypeName).join([", "]));
  };
  var __embind_register_class = (rawType, rawPointerType, rawConstPointerType, baseClassRawType, getActualTypeSignature, getActualType, upcastSignature, upcast, downcastSignature, downcast, name, destructorSignature, rawDestructor) => {
    name = AsciiToString(name);
    getActualType = embind__requireFunction(getActualTypeSignature, getActualType);
    upcast &&= embind__requireFunction(upcastSignature, upcast);
    downcast &&= embind__requireFunction(downcastSignature, downcast);
    rawDestructor = embind__requireFunction(destructorSignature, rawDestructor);
    var legalFunctionName = makeLegalFunctionName(name);
    exposePublicSymbol(legalFunctionName, function() {
      throwUnboundTypeError(`Cannot construct ${name} due to unbound types`, [baseClassRawType]);
    });
    whenDependentTypesAreResolved([rawType, rawPointerType, rawConstPointerType], baseClassRawType ? [baseClassRawType] : [], (base) => {
      base = base[0];
      var baseClass;
      var basePrototype;
      if (baseClassRawType) {
        baseClass = base.registeredClass;
        basePrototype = baseClass.instancePrototype;
      } else {
        basePrototype = ClassHandle.prototype;
      }
      var constructor = createNamedFunction(name, function(...args) {
        if (Object.getPrototypeOf(this) !== instancePrototype) {
          throw new BindingError(`Use 'new' to construct ${name}`);
        }
        if (void 0 === registeredClass.constructor_body) {
          throw new BindingError(`${name} has no accessible constructor`);
        }
        var body = registeredClass.constructor_body[args.length];
        if (void 0 === body) {
          throw new BindingError(`Tried to invoke ctor of ${name} with invalid number of parameters (${args.length}) - expected (${Object.keys(registeredClass.constructor_body).toString()}) parameters instead!`);
        }
        return body.apply(this, args);
      });
      var instancePrototype = Object.create(basePrototype, { constructor: { value: constructor } });
      constructor.prototype = instancePrototype;
      var registeredClass = new RegisteredClass(name, constructor, instancePrototype, rawDestructor, baseClass, getActualType, upcast, downcast);
      if (registeredClass.baseClass) {
        registeredClass.baseClass.__derivedClasses ??= [];
        registeredClass.baseClass.__derivedClasses.push(registeredClass);
      }
      var referenceConverter = new RegisteredPointer(name, registeredClass, true, false, false);
      var pointerConverter = new RegisteredPointer(name + "*", registeredClass, false, false, false);
      var constPointerConverter = new RegisteredPointer(name + " const*", registeredClass, false, true, false);
      registeredPointers[rawType] = { pointerType: pointerConverter, constPointerType: constPointerConverter };
      replacePublicSymbol(legalFunctionName, constructor);
      return [referenceConverter, pointerConverter, constPointerConverter];
    });
  };
  var emval_freelist = [];
  var emval_handles = [0, 1, , 1, null, 1, true, 1, false, 1];
  var __emval_decref = (handle) => {
    if (handle > 9 && 0 === --emval_handles[handle + 1]) {
      emval_handles[handle] = void 0;
      emval_freelist.push(handle);
    }
  };
  var Emval = { toValue: (handle) => {
    if (!handle) {
      throwBindingError(`Cannot use deleted val. handle = ${handle}`);
    }
    return emval_handles[handle];
  }, toHandle: (value) => {
    switch (value) {
      case void 0:
        return 2;
      case null:
        return 4;
      case true:
        return 6;
      case false:
        return 8;
      default: {
        const handle = emval_freelist.pop() || emval_handles.length;
        emval_handles[handle] = value;
        emval_handles[handle + 1] = 1;
        return handle;
      }
    }
  } };
  var EmValType = { name: "emscripten::val", fromWireType: (handle) => {
    var rv = Emval.toValue(handle);
    __emval_decref(handle);
    return rv;
  }, toWireType: (destructors, value) => Emval.toHandle(value), readValueFromPointer: readPointer, destructorFunction: null };
  var __embind_register_emval = (rawType) => registerType(rawType, EmValType);
  var enumReadValueFromPointer = (name, width, signed) => {
    switch (width) {
      case 1:
        return signed ? function(pointer) {
          return this.fromWireType(HEAP8[pointer]);
        } : function(pointer) {
          return this.fromWireType(HEAPU8[pointer]);
        };
      case 2:
        return signed ? function(pointer) {
          return this.fromWireType(HEAP16[pointer >> 1]);
        } : function(pointer) {
          return this.fromWireType(HEAPU16[pointer >> 1]);
        };
      case 4:
        return signed ? function(pointer) {
          return this.fromWireType(HEAP32[pointer >> 2]);
        } : function(pointer) {
          return this.fromWireType(HEAPU32[pointer >> 2]);
        };
      default:
        throw new TypeError(`invalid integer width (${width}): ${name}`);
    }
  };
  var __embind_register_enum = (rawType, name, size, isSigned) => {
    name = AsciiToString(name);
    function ctor() {
    }
    ctor.values = {};
    registerType(rawType, { name, constructor: ctor, fromWireType: function(c) {
      return this.constructor.values[c];
    }, toWireType: (destructors, c) => c.value, readValueFromPointer: enumReadValueFromPointer(name, size, isSigned), destructorFunction: null });
    exposePublicSymbol(name, ctor);
  };
  var requireRegisteredType = (rawType, humanName) => {
    var impl = registeredTypes[rawType];
    if (void 0 === impl) {
      throwBindingError(`${humanName} has unknown type ${getTypeName(rawType)}`);
    }
    return impl;
  };
  var __embind_register_enum_value = (rawEnumType, name, enumValue) => {
    var enumType = requireRegisteredType(rawEnumType, "enum");
    name = AsciiToString(name);
    var Enum = enumType.constructor;
    var Value = Object.create(enumType.constructor.prototype, { value: { value: enumValue }, constructor: { value: createNamedFunction(`${enumType.name}_${name}`, function() {
    }) } });
    Enum.values[enumValue] = Value;
    Enum[name] = Value;
  };
  var floatReadValueFromPointer = (name, width) => {
    switch (width) {
      case 4:
        return function(pointer) {
          return this.fromWireType(HEAPF32[pointer >> 2]);
        };
      case 8:
        return function(pointer) {
          return this.fromWireType(HEAPF64[pointer >> 3]);
        };
      default:
        throw new TypeError(`invalid float width (${width}): ${name}`);
    }
  };
  var __embind_register_float = (rawType, name, size) => {
    name = AsciiToString(name);
    registerType(rawType, { name, fromWireType: (value) => value, toWireType: (destructors, value) => value, readValueFromPointer: floatReadValueFromPointer(name, size), destructorFunction: null });
  };
  function usesDestructorStack(argTypes) {
    for (var i = 1; i < argTypes.length; ++i) {
      if (argTypes[i] !== null && argTypes[i].destructorFunction === void 0) {
        return true;
      }
    }
    return false;
  }
  function craftInvokerFunction(humanName, argTypes, classType, cppInvokerFunc, cppTargetFunc, isAsync) {
    var argCount = argTypes.length;
    if (argCount < 2) {
      throwBindingError("argTypes array size mismatch! Must at least get return value and 'this' types!");
    }
    var isClassMethodFunc = argTypes[1] !== null && classType !== null;
    var needsDestructorStack = usesDestructorStack(argTypes);
    var returns = !argTypes[0].isVoid;
    var expectedArgCount = argCount - 2;
    var argsWired = new Array(expectedArgCount);
    var invokerFuncArgs = [];
    var destructors = [];
    var invokerFn = function(...args) {
      destructors.length = 0;
      var thisWired;
      invokerFuncArgs.length = isClassMethodFunc ? 2 : 1;
      invokerFuncArgs[0] = cppTargetFunc;
      if (isClassMethodFunc) {
        thisWired = argTypes[1].toWireType(destructors, this);
        invokerFuncArgs[1] = thisWired;
      }
      for (var i = 0; i < expectedArgCount; ++i) {
        argsWired[i] = argTypes[i + 2].toWireType(destructors, args[i]);
        invokerFuncArgs.push(argsWired[i]);
      }
      var rv = cppInvokerFunc(...invokerFuncArgs);
      function onDone(rv2) {
        if (needsDestructorStack) {
          runDestructors(destructors);
        } else {
          for (var i2 = isClassMethodFunc ? 1 : 2; i2 < argTypes.length; i2++) {
            var param = i2 === 1 ? thisWired : argsWired[i2 - 2];
            if (argTypes[i2].destructorFunction !== null) {
              argTypes[i2].destructorFunction(param);
            }
          }
        }
        if (returns) {
          return argTypes[0].fromWireType(rv2);
        }
      }
      return onDone(rv);
    };
    return createNamedFunction(humanName, invokerFn);
  }
  var heap32VectorToArray = (count2, firstElement) => {
    var array = [];
    for (var i = 0; i < count2; i++) {
      array.push(HEAPU32[firstElement + i * 4 >> 2]);
    }
    return array;
  };
  var getFunctionName = (signature) => {
    signature = signature.trim();
    const argsIndex = signature.indexOf("(");
    if (argsIndex === -1) return signature;
    return signature.slice(0, argsIndex);
  };
  var __embind_register_function = (name, argCount, rawArgTypesAddr, signature, rawInvoker, fn, isAsync, isNonnullReturn) => {
    var argTypes = heap32VectorToArray(argCount, rawArgTypesAddr);
    name = AsciiToString(name);
    name = getFunctionName(name);
    rawInvoker = embind__requireFunction(signature, rawInvoker, isAsync);
    exposePublicSymbol(name, function() {
      throwUnboundTypeError(`Cannot call ${name} due to unbound types`, argTypes);
    }, argCount - 1);
    whenDependentTypesAreResolved([], argTypes, (argTypes2) => {
      var invokerArgsArray = [argTypes2[0], null].concat(argTypes2.slice(1));
      replacePublicSymbol(name, craftInvokerFunction(name, invokerArgsArray, null, rawInvoker, fn, isAsync), argCount - 1);
      return [];
    });
  };
  var __embind_register_integer = (primitiveType, name, size, minRange, maxRange) => {
    name = AsciiToString(name);
    const isUnsignedType = minRange === 0;
    let fromWireType = (value) => value;
    if (isUnsignedType) {
      var bitshift = 32 - 8 * size;
      fromWireType = (value) => value << bitshift >>> bitshift;
      maxRange = fromWireType(maxRange);
    }
    registerType(primitiveType, { name, fromWireType, toWireType: (destructors, value) => value, readValueFromPointer: integerReadValueFromPointer(name, size, minRange !== 0), destructorFunction: null });
  };
  var __embind_register_memory_view = (rawType, dataTypeIndex, name) => {
    var typeMapping = [Int8Array, Uint8Array, Int16Array, Uint16Array, Int32Array, Uint32Array, Float32Array, Float64Array, BigInt64Array, BigUint64Array];
    var TA = typeMapping[dataTypeIndex];
    function decodeMemoryView(handle) {
      var size = HEAPU32[handle >> 2];
      var data = HEAPU32[handle + 4 >> 2];
      return new TA(HEAP8.buffer, data, size);
    }
    name = AsciiToString(name);
    registerType(rawType, { name, fromWireType: decodeMemoryView, readValueFromPointer: decodeMemoryView }, { ignoreDuplicateRegistrations: true });
  };
  var stringToUTF8Array = (str, heap, outIdx, maxBytesToWrite) => {
    if (!(maxBytesToWrite > 0)) return 0;
    var startIdx = outIdx;
    var endIdx = outIdx + maxBytesToWrite - 1;
    for (var i = 0; i < str.length; ++i) {
      var u = str.codePointAt(i);
      if (u <= 127) {
        if (outIdx >= endIdx) break;
        heap[outIdx++] = u;
      } else if (u <= 2047) {
        if (outIdx + 1 >= endIdx) break;
        heap[outIdx++] = 192 | u >> 6;
        heap[outIdx++] = 128 | u & 63;
      } else if (u <= 65535) {
        if (outIdx + 2 >= endIdx) break;
        heap[outIdx++] = 224 | u >> 12;
        heap[outIdx++] = 128 | u >> 6 & 63;
        heap[outIdx++] = 128 | u & 63;
      } else {
        if (outIdx + 3 >= endIdx) break;
        heap[outIdx++] = 240 | u >> 18;
        heap[outIdx++] = 128 | u >> 12 & 63;
        heap[outIdx++] = 128 | u >> 6 & 63;
        heap[outIdx++] = 128 | u & 63;
        i++;
      }
    }
    heap[outIdx] = 0;
    return outIdx - startIdx;
  };
  var stringToUTF8 = (str, outPtr, maxBytesToWrite) => stringToUTF8Array(str, HEAPU8, outPtr, maxBytesToWrite);
  var lengthBytesUTF8 = (str) => {
    var len = 0;
    for (var i = 0; i < str.length; ++i) {
      var c = str.charCodeAt(i);
      if (c <= 127) {
        len++;
      } else if (c <= 2047) {
        len += 2;
      } else if (c >= 55296 && c <= 57343) {
        len += 4;
        ++i;
      } else {
        len += 3;
      }
    }
    return len;
  };
  var __embind_register_std_string = (rawType, name) => {
    name = AsciiToString(name);
    var stdStringIsUTF8 = true;
    registerType(rawType, { name, fromWireType(value) {
      var length = HEAPU32[value >> 2];
      var payload = value + 4;
      var str;
      if (stdStringIsUTF8) {
        str = UTF8ToString(payload, length, true);
      } else {
        str = "";
        for (var i = 0; i < length; ++i) {
          str += String.fromCharCode(HEAPU8[payload + i]);
        }
      }
      _free(value);
      return str;
    }, toWireType(destructors, value) {
      if (value instanceof ArrayBuffer) {
        value = new Uint8Array(value);
      }
      var length;
      var valueIsOfTypeString = typeof value == "string";
      if (!(valueIsOfTypeString || ArrayBuffer.isView(value) && value.BYTES_PER_ELEMENT == 1)) {
        throwBindingError("Cannot pass non-string to std::string");
      }
      if (stdStringIsUTF8 && valueIsOfTypeString) {
        length = lengthBytesUTF8(value);
      } else {
        length = value.length;
      }
      var base = _malloc(4 + length + 1);
      var ptr = base + 4;
      HEAPU32[base >> 2] = length;
      if (valueIsOfTypeString) {
        if (stdStringIsUTF8) {
          stringToUTF8(value, ptr, length + 1);
        } else {
          for (var i = 0; i < length; ++i) {
            var charCode = value.charCodeAt(i);
            if (charCode > 255) {
              _free(base);
              throwBindingError("String has UTF-16 code units that do not fit in 8 bits");
            }
            HEAPU8[ptr + i] = charCode;
          }
        }
      } else {
        HEAPU8.set(value, ptr);
      }
      if (destructors !== null) {
        destructors.push(_free, base);
      }
      return base;
    }, readValueFromPointer: readPointer, destructorFunction(ptr) {
      _free(ptr);
    } });
  };
  var UTF16Decoder = typeof TextDecoder != "undefined" ? new TextDecoder("utf-16le") : void 0;
  var UTF16ToString = (ptr, maxBytesToRead, ignoreNul) => {
    var idx = ptr >> 1;
    var endIdx = findStringEnd(HEAPU16, idx, maxBytesToRead / 2, ignoreNul);
    if (endIdx - idx > 16 && UTF16Decoder) return UTF16Decoder.decode(HEAPU16.subarray(idx, endIdx));
    var str = "";
    for (var i = idx; i < endIdx; ++i) {
      var codeUnit = HEAPU16[i];
      str += String.fromCharCode(codeUnit);
    }
    return str;
  };
  var stringToUTF16 = (str, outPtr, maxBytesToWrite) => {
    maxBytesToWrite ??= 2147483647;
    if (maxBytesToWrite < 2) return 0;
    maxBytesToWrite -= 2;
    var startPtr = outPtr;
    var numCharsToWrite = maxBytesToWrite < str.length * 2 ? maxBytesToWrite / 2 : str.length;
    for (var i = 0; i < numCharsToWrite; ++i) {
      var codeUnit = str.charCodeAt(i);
      HEAP16[outPtr >> 1] = codeUnit;
      outPtr += 2;
    }
    HEAP16[outPtr >> 1] = 0;
    return outPtr - startPtr;
  };
  var lengthBytesUTF16 = (str) => str.length * 2;
  var UTF32ToString = (ptr, maxBytesToRead, ignoreNul) => {
    var str = "";
    var startIdx = ptr >> 2;
    for (var i = 0; !(i >= maxBytesToRead / 4); i++) {
      var utf32 = HEAPU32[startIdx + i];
      if (!utf32 && !ignoreNul) break;
      str += String.fromCodePoint(utf32);
    }
    return str;
  };
  var stringToUTF32 = (str, outPtr, maxBytesToWrite) => {
    maxBytesToWrite ??= 2147483647;
    if (maxBytesToWrite < 4) return 0;
    var startPtr = outPtr;
    var endPtr = startPtr + maxBytesToWrite - 4;
    for (var i = 0; i < str.length; ++i) {
      var codePoint = str.codePointAt(i);
      if (codePoint > 65535) {
        i++;
      }
      HEAP32[outPtr >> 2] = codePoint;
      outPtr += 4;
      if (outPtr + 4 > endPtr) break;
    }
    HEAP32[outPtr >> 2] = 0;
    return outPtr - startPtr;
  };
  var lengthBytesUTF32 = (str) => {
    var len = 0;
    for (var i = 0; i < str.length; ++i) {
      var codePoint = str.codePointAt(i);
      if (codePoint > 65535) {
        i++;
      }
      len += 4;
    }
    return len;
  };
  var __embind_register_std_wstring = (rawType, charSize, name) => {
    name = AsciiToString(name);
    var decodeString, encodeString, lengthBytesUTF;
    if (charSize === 2) {
      decodeString = UTF16ToString;
      encodeString = stringToUTF16;
      lengthBytesUTF = lengthBytesUTF16;
    } else {
      decodeString = UTF32ToString;
      encodeString = stringToUTF32;
      lengthBytesUTF = lengthBytesUTF32;
    }
    registerType(rawType, { name, fromWireType: (value) => {
      var length = HEAPU32[value >> 2];
      var str = decodeString(value + 4, length * charSize, true);
      _free(value);
      return str;
    }, toWireType: (destructors, value) => {
      if (!(typeof value == "string")) {
        throwBindingError(`Cannot pass non-string to C++ string type ${name}`);
      }
      var length = lengthBytesUTF(value);
      var ptr = _malloc(4 + length + charSize);
      HEAPU32[ptr >> 2] = length / charSize;
      encodeString(value, ptr + 4, length + charSize);
      if (destructors !== null) {
        destructors.push(_free, ptr);
      }
      return ptr;
    }, readValueFromPointer: readPointer, destructorFunction(ptr) {
      _free(ptr);
    } });
  };
  var __embind_register_value_object = (rawType, name, constructorSignature, rawConstructor, destructorSignature, rawDestructor) => {
    structRegistrations[rawType] = { name: AsciiToString(name), rawConstructor: embind__requireFunction(constructorSignature, rawConstructor), rawDestructor: embind__requireFunction(destructorSignature, rawDestructor), fields: [] };
  };
  var __embind_register_value_object_field = (structType, fieldName, getterReturnType, getterSignature, getter, getterContext, setterArgumentType, setterSignature, setter, setterContext) => {
    structRegistrations[structType].fields.push({ fieldName: AsciiToString(fieldName), getterReturnType, getter: embind__requireFunction(getterSignature, getter), getterContext, setterArgumentType, setter: embind__requireFunction(setterSignature, setter), setterContext });
  };
  var __embind_register_void = (rawType, name) => {
    name = AsciiToString(name);
    registerType(rawType, { isVoid: true, name, fromWireType: () => void 0, toWireType: (destructors, o) => void 0 });
  };
  var __emscripten_throw_longjmp = () => {
    throw Infinity;
  };
  var emval_methodCallers = [];
  var emval_addMethodCaller = (caller) => {
    var id = emval_methodCallers.length;
    emval_methodCallers.push(caller);
    return id;
  };
  var emval_lookupTypes = (argCount, argTypes) => {
    var a = new Array(argCount);
    for (var i = 0; i < argCount; ++i) {
      a[i] = requireRegisteredType(HEAPU32[argTypes + i * 4 >> 2], `parameter ${i}`);
    }
    return a;
  };
  var emval_returnValue = (toReturnWire, destructorsRef, handle) => {
    var destructors = [];
    var result = toReturnWire(destructors, handle);
    if (destructors.length) {
      HEAPU32[destructorsRef >> 2] = Emval.toHandle(destructors);
    }
    return result;
  };
  var emval_symbols = {};
  var getStringOrSymbol = (address) => {
    var symbol = emval_symbols[address];
    if (symbol === void 0) {
      return AsciiToString(address);
    }
    return symbol;
  };
  var __emval_create_invoker = (argCount, argTypesPtr, kind) => {
    var GenericWireTypeSize = 8;
    var [retType, ...argTypes] = emval_lookupTypes(argCount, argTypesPtr);
    var toReturnWire = retType.toWireType.bind(retType);
    var argFromPtr = argTypes.map((type) => type.readValueFromPointer.bind(type));
    argCount--;
    var argN = new Array(argCount);
    var invokerFunction = (handle, methodName, destructorsRef, args) => {
      var offset = 0;
      for (var i = 0; i < argCount; ++i) {
        argN[i] = argFromPtr[i](args + offset);
        offset += GenericWireTypeSize;
      }
      var rv;
      switch (kind) {
        case 0:
          rv = Emval.toValue(handle).apply(null, argN);
          break;
        case 2:
          rv = Reflect.construct(Emval.toValue(handle), argN);
          break;
        case 3:
          rv = argN[0];
          break;
        case 1:
          rv = Emval.toValue(handle)[getStringOrSymbol(methodName)](...argN);
          break;
      }
      return emval_returnValue(toReturnWire, destructorsRef, rv);
    };
    var functionName = `methodCaller<(${argTypes.map((t) => t.name)}) => ${retType.name}>`;
    return emval_addMethodCaller(createNamedFunction(functionName, invokerFunction));
  };
  var __emval_incref = (handle) => {
    if (handle > 9) {
      emval_handles[handle + 1] += 1;
    }
  };
  var __emval_invoke = (caller, handle, methodName, destructorsRef, args) => emval_methodCallers[caller](handle, methodName, destructorsRef, args);
  var __emval_new_array = () => Emval.toHandle([]);
  var __emval_new_cstring = (v) => Emval.toHandle(getStringOrSymbol(v));
  var __emval_new_object = () => Emval.toHandle({});
  var __emval_run_destructors = (handle) => {
    var destructors = Emval.toValue(handle);
    runDestructors(destructors);
    __emval_decref(handle);
  };
  var __emval_set_property = (handle, key, value) => {
    handle = Emval.toValue(handle);
    key = Emval.toValue(key);
    value = Emval.toValue(value);
    handle[key] = value;
  };
  var INT53_MAX = 9007199254740992;
  var INT53_MIN = -9007199254740992;
  var bigintToI53Checked = (num) => num < INT53_MIN || num > INT53_MAX ? NaN : Number(num);
  function __gmtime_js(time, tmPtr) {
    time = bigintToI53Checked(time);
    var date = new Date(time * 1e3);
    HEAP32[tmPtr >> 2] = date.getUTCSeconds();
    HEAP32[tmPtr + 4 >> 2] = date.getUTCMinutes();
    HEAP32[tmPtr + 8 >> 2] = date.getUTCHours();
    HEAP32[tmPtr + 12 >> 2] = date.getUTCDate();
    HEAP32[tmPtr + 16 >> 2] = date.getUTCMonth();
    HEAP32[tmPtr + 20 >> 2] = date.getUTCFullYear() - 1900;
    HEAP32[tmPtr + 24 >> 2] = date.getUTCDay();
    var start = Date.UTC(date.getUTCFullYear(), 0, 1, 0, 0, 0, 0);
    var yday = (date.getTime() - start) / (1e3 * 60 * 60 * 24) | 0;
    HEAP32[tmPtr + 28 >> 2] = yday;
  }
  var __tzset_js = (timezone, daylight, std_name, dst_name) => {
    var currentYear = (/* @__PURE__ */ new Date()).getFullYear();
    var winter = new Date(currentYear, 0, 1);
    var summer = new Date(currentYear, 6, 1);
    var winterOffset = winter.getTimezoneOffset();
    var summerOffset = summer.getTimezoneOffset();
    var stdTimezoneOffset = Math.max(winterOffset, summerOffset);
    HEAPU32[timezone >> 2] = stdTimezoneOffset * 60;
    HEAP32[daylight >> 2] = Number(winterOffset != summerOffset);
    var extractZone = (timezoneOffset) => {
      var sign = timezoneOffset >= 0 ? "-" : "+";
      var absOffset = Math.abs(timezoneOffset);
      var hours = String(Math.floor(absOffset / 60)).padStart(2, "0");
      var minutes = String(absOffset % 60).padStart(2, "0");
      return `UTC${sign}${hours}${minutes}`;
    };
    var winterName = extractZone(winterOffset);
    var summerName = extractZone(summerOffset);
    if (summerOffset < winterOffset) {
      stringToUTF8(winterName, std_name, 17);
      stringToUTF8(summerName, dst_name, 17);
    } else {
      stringToUTF8(winterName, dst_name, 17);
      stringToUTF8(summerName, std_name, 17);
    }
  };
  var _emscripten_date_now = () => Date.now();
  var getHeapMax = () => 1073741824;
  var alignMemory = (size, alignment) => Math.ceil(size / alignment) * alignment;
  var growMemory = (size) => {
    var oldHeapSize = wasmMemory.buffer.byteLength;
    var pages = (size - oldHeapSize + 65535) / 65536 | 0;
    try {
      wasmMemory.grow(pages);
      updateMemoryViews();
      return 1;
    } catch (e) {
    }
  };
  var _emscripten_resize_heap = (requestedSize) => {
    var oldSize = HEAPU8.length;
    requestedSize >>>= 0;
    var maxHeapSize = getHeapMax();
    if (requestedSize > maxHeapSize) {
      return false;
    }
    for (var cutDown = 1; cutDown <= 4; cutDown *= 2) {
      var overGrownHeapSize = oldSize * (1 + 0.2 / cutDown);
      overGrownHeapSize = Math.min(overGrownHeapSize, requestedSize + 100663296);
      var newSize = Math.min(maxHeapSize, alignMemory(Math.max(requestedSize, overGrownHeapSize), 65536));
      var replacement = growMemory(newSize);
      if (replacement) {
        return true;
      }
    }
    return false;
  };
  var ENV = {};
  var getExecutableName = () => thisProgram || "./this.program";
  var getEnvStrings = () => {
    if (!getEnvStrings.strings) {
      var lang = (typeof navigator == "object" && navigator.language || "C").replace("-", "_") + ".UTF-8";
      var env = { USER: "web_user", LOGNAME: "web_user", PATH: "/", PWD: "/", HOME: "/home/web_user", LANG: lang, _: getExecutableName() };
      for (var x in ENV) {
        if (ENV[x] === void 0) delete env[x];
        else env[x] = ENV[x];
      }
      var strings = [];
      for (var x in env) {
        strings.push(`${x}=${env[x]}`);
      }
      getEnvStrings.strings = strings;
    }
    return getEnvStrings.strings;
  };
  var _environ_get = (__environ, environ_buf) => {
    var bufSize = 0;
    var envp = 0;
    for (var string of getEnvStrings()) {
      var ptr = environ_buf + bufSize;
      HEAPU32[__environ + envp >> 2] = ptr;
      bufSize += stringToUTF8(string, ptr, Infinity) + 1;
      envp += 4;
    }
    return 0;
  };
  var _environ_sizes_get = (penviron_count, penviron_buf_size) => {
    var strings = getEnvStrings();
    HEAPU32[penviron_count >> 2] = strings.length;
    var bufSize = 0;
    for (var string of strings) {
      bufSize += lengthBytesUTF8(string) + 1;
    }
    HEAPU32[penviron_buf_size >> 2] = bufSize;
    return 0;
  };
  var runtimeKeepaliveCounter = 0;
  var keepRuntimeAlive = () => noExitRuntime || runtimeKeepaliveCounter > 0;
  var _proc_exit = (code) => {
    EXITSTATUS = code;
    if (!keepRuntimeAlive()) {
      Module2["onExit"]?.(code);
      ABORT = true;
    }
    quit_(code, new ExitStatus(code));
  };
  var exitJS = (status, implicit) => {
    EXITSTATUS = status;
    _proc_exit(status);
  };
  var _exit = exitJS;
  var _fd_close = (fd) => 52;
  var _fd_read = (fd, iov, iovcnt, pnum) => 52;
  function _fd_seek(fd, offset, whence, newOffset) {
    offset = bigintToI53Checked(offset);
    return 70;
  }
  var printCharBuffers = [null, [], []];
  var printChar = (stream, curr) => {
    var buffer = printCharBuffers[stream];
    if (curr === 0 || curr === 10) {
      (stream === 1 ? out : err)(UTF8ArrayToString(buffer));
      buffer.length = 0;
    } else {
      buffer.push(curr);
    }
  };
  var _fd_write = (fd, iov, iovcnt, pnum) => {
    var num = 0;
    for (var i = 0; i < iovcnt; i++) {
      var ptr = HEAPU32[iov >> 2];
      var len = HEAPU32[iov + 4 >> 2];
      iov += 8;
      for (var j = 0; j < len; j++) {
        printChar(fd, HEAPU8[ptr + j]);
      }
      num += len;
    }
    HEAPU32[pnum >> 2] = num;
    return 0;
  };
  init_ClassHandle();
  init_RegisteredPointer();
  {
    if (Module2["noExitRuntime"]) noExitRuntime = Module2["noExitRuntime"];
    if (Module2["print"]) out = Module2["print"];
    if (Module2["printErr"]) err = Module2["printErr"];
    if (Module2["wasmBinary"]) wasmBinary = Module2["wasmBinary"];
    if (Module2["arguments"]) arguments_ = Module2["arguments"];
    if (Module2["thisProgram"]) thisProgram = Module2["thisProgram"];
    if (Module2["preInit"]) {
      if (typeof Module2["preInit"] == "function") Module2["preInit"] = [Module2["preInit"]];
      while (Module2["preInit"].length > 0) {
        Module2["preInit"].shift()();
      }
    }
  }
  Module2["UTF8ToString"] = UTF8ToString;
  var ___getTypeName, _hc_abi_version, _hc_build_id, _hc_error, _hc_error_code, _hc_error_subcode, _hc_decode, _hc_frame, _hc_frame_free, _hc_icc, _hc_icc_create, _hc_icc_apply, _hc_icc_free, _hc_icc_is_srgb, _hc_icc_shaper, _hc_srgb_profile, _malloc, _free, _hc_jpeg, _setThrew, __emscripten_stack_restore, _emscripten_stack_get_current;
  function assignWasmExports(wasmExports2) {
    ___getTypeName = wasmExports2["Z"];
    Module2["_hc_abi_version"] = _hc_abi_version = wasmExports2["_"];
    Module2["_hc_build_id"] = _hc_build_id = wasmExports2["$"];
    Module2["_hc_error"] = _hc_error = wasmExports2["aa"];
    Module2["_hc_error_code"] = _hc_error_code = wasmExports2["ba"];
    Module2["_hc_error_subcode"] = _hc_error_subcode = wasmExports2["ca"];
    Module2["_hc_decode"] = _hc_decode = wasmExports2["da"];
    Module2["_hc_frame"] = _hc_frame = wasmExports2["ea"];
    Module2["_hc_frame_free"] = _hc_frame_free = wasmExports2["fa"];
    Module2["_hc_icc"] = _hc_icc = wasmExports2["ga"];
    Module2["_hc_icc_create"] = _hc_icc_create = wasmExports2["ha"];
    Module2["_hc_icc_apply"] = _hc_icc_apply = wasmExports2["ia"];
    Module2["_hc_icc_free"] = _hc_icc_free = wasmExports2["ja"];
    Module2["_hc_icc_is_srgb"] = _hc_icc_is_srgb = wasmExports2["ka"];
    Module2["_hc_icc_shaper"] = _hc_icc_shaper = wasmExports2["la"];
    Module2["_hc_srgb_profile"] = _hc_srgb_profile = wasmExports2["ma"];
    Module2["_malloc"] = _malloc = wasmExports2["na"];
    Module2["_free"] = _free = wasmExports2["oa"];
    Module2["_hc_jpeg"] = _hc_jpeg = wasmExports2["pa"];
    _setThrew = wasmExports2["ra"];
    __emscripten_stack_restore = wasmExports2["sa"];
    _emscripten_stack_get_current = wasmExports2["ta"];
  }
  var wasmImports = { b: ___assert_fail, m: ___cxa_throw, x: ___syscall_fcntl64, L: ___syscall_ioctl, M: ___syscall_openat, E: ___syscall_rmdir, u: ___syscall_unlinkat, B: __abort_js, W: __embind_finalize_value_object, z: __embind_register_bigint, S: __embind_register_bool, p: __embind_register_class, Q: __embind_register_emval, i: __embind_register_enum, a: __embind_register_enum_value, y: __embind_register_float, c: __embind_register_function, j: __embind_register_integer, e: __embind_register_memory_view, R: __embind_register_std_string, q: __embind_register_std_wstring, A: __embind_register_value_object, s: __embind_register_value_object_field, T: __embind_register_void, C: __emscripten_throw_longjmp, h: __emval_create_invoker, d: __emval_decref, U: __emval_incref, g: __emval_invoke, r: __emval_new_array, l: __emval_new_cstring, o: __emval_new_object, f: __emval_run_destructors, k: __emval_set_property, F: __gmtime_js, G: __tzset_js, N: _emscripten_date_now, D: _emscripten_resize_heap, I: _environ_get, J: _environ_sizes_get, O: _exit, v: _fd_close, K: _fd_read, H: _fd_seek, w: _fd_write, P: invoke_iiii, n: invoke_vi, V: invoke_vii, t: invoke_viii };
  function invoke_vi(index, a1) {
    var sp = stackSave();
    try {
      getWasmTableEntry(index)(a1);
    } catch (e) {
      stackRestore(sp);
      if (e !== e + 0) throw e;
      _setThrew(1, 0);
    }
  }
  function invoke_viii(index, a1, a2, a3) {
    var sp = stackSave();
    try {
      getWasmTableEntry(index)(a1, a2, a3);
    } catch (e) {
      stackRestore(sp);
      if (e !== e + 0) throw e;
      _setThrew(1, 0);
    }
  }
  function invoke_vii(index, a1, a2) {
    var sp = stackSave();
    try {
      getWasmTableEntry(index)(a1, a2);
    } catch (e) {
      stackRestore(sp);
      if (e !== e + 0) throw e;
      _setThrew(1, 0);
    }
  }
  function invoke_iiii(index, a1, a2, a3) {
    var sp = stackSave();
    try {
      return getWasmTableEntry(index)(a1, a2, a3);
    } catch (e) {
      stackRestore(sp);
      if (e !== e + 0) throw e;
      _setThrew(1, 0);
    }
  }
  function run() {
    preRun();
    function doRun() {
      Module2["calledRun"] = true;
      if (ABORT) return;
      initRuntime();
      readyPromiseResolve?.(Module2);
      Module2["onRuntimeInitialized"]?.();
      postRun();
    }
    if (Module2["setStatus"]) {
      Module2["setStatus"]("Running...");
      setTimeout(() => {
        setTimeout(() => Module2["setStatus"](""), 1);
        doRun();
      }, 1);
    } else {
      doRun();
    }
  }
  var wasmExports;
  wasmExports = await createWasm();
  run();
  if (runtimeInitialized) {
    moduleRtn = Module2;
  } else {
    moduleRtn = new Promise((resolve, reject) => {
      readyPromiseResolve = resolve;
      readyPromiseReject = reject;
    });
  }
  ;
  return moduleRtn;
}
var codec_default = Module;

// packages/codec-hevc/src/shaper.ts
var count = 4097;
var oetf = new Float32Array(65537);
for (let i = 0; i < oetf.length; i++) {
  const n = i / 65536;
  oetf[i] = n <= 31308e-7 ? n * 12.92 : 1.055 * n ** (1 / 2.4) - 0.055;
}
function interpolate(table, offset, n, size) {
  const x = Math.max(0, Math.min(1, n)) * (size - 1);
  const low = Math.min(size - 2, Math.floor(x));
  const fraction = x - low;
  return (table[offset + low] ?? 0) * (1 - fraction) + (table[offset + low + 1] ?? 0) * fraction;
}
var encode = (value) => value < 0 ? value * 12.92 : value > 1 ? 1.055 * value ** (1 / 2.4) - 0.055 : interpolate(oetf, 0, value, oetf.length);
function createShaper(data) {
  return (input) => {
    const output = new Float32Array(input.length);
    for (let i = 0; i < input.length; i += 3) {
      const r = interpolate(data, 9, input[i] ?? 0, count);
      const g = interpolate(data, 9 + count, input[i + 1] ?? 0, count);
      const b = interpolate(data, 9 + count * 2, input[i + 2] ?? 0, count);
      for (let c = 0; c < 3; c++)
        output[i + c] = encode(
          (data[c * 3] ?? 0) * r + (data[c * 3 + 1] ?? 0) * g + (data[c * 3 + 2] ?? 0) * b
        );
    }
    return output;
  };
}
function createByteShaper(data) {
  const curves = new Float64Array(3 * 256);
  for (let c = 0; c < 3; c++)
    for (let n = 0; n < 256; n++)
      curves[c * 256 + n] = interpolate(data, 9 + c * count, Math.fround(n / 255), count);
  return (input) => {
    const output = new Float32Array(input.length);
    for (let i = 0; i < input.length; i += 3) {
      const r = curves[input[i] ?? 0] ?? 0;
      const g = curves[256 + (input[i + 1] ?? 0)] ?? 0;
      const b = curves[512 + (input[i + 2] ?? 0)] ?? 0;
      for (let c = 0; c < 3; c++)
        output[i + c] = encode(
          (data[c * 3] ?? 0) * r + (data[c * 3 + 1] ?? 0) * g + (data[c * 3 + 2] ?? 0) * b
        );
    }
    return output;
  };
}

// packages/codec-hevc/src/index.ts
async function createNativeCodec(wasmUrl, wasmBinary) {
  let module;
  try {
    module = await codec_default({
      ...wasmUrl ? { locateFile: () => wasmUrl } : {},
      ...wasmBinary ? { wasmBinary } : {}
    });
    if (module._hc_abi_version?.() !== 1 || module.UTF8ToString(module._hc_build_id()) !== "portable-libheif-f223c23-de265-1.1.3-emsdk-4.0.15-bridge3")
      throw new HeifError("WASM_INIT_FAILED", "init", "WASM ABI or build ID differs from the codec wrapper");
  } catch (cause) {
    if (cause instanceof HeifError) throw cause;
    throw new HeifError("WASM_INIT_FAILED", "init", "Unable to initialize the HEVC WASM asset", { cause });
  }
  let allocations = 0;
  let srgbProfile;
  const allocate = (size) => {
    const p = module._malloc(size);
    if (!p) throw new HeifError("MEMORY_BUDGET_EXCEEDED", "decode", "WASM allocation failed");
    allocations++;
    return p;
  };
  const release = (p) => {
    if (p) {
      module._free(p);
      allocations--;
    }
  };
  const nativeError = (stage) => {
    const code = module._hc_error_code();
    return new HeifError(
      code === 6 ? "MEMORY_BUDGET_EXCEEDED" : code === 4 ? "UNSUPPORTED_CODEC" : stage === "color" ? "COLOR_PROFILE_UNSUPPORTED" : stage === "encode" ? "ENCODE_FAILED" : "DECODE_FAILED",
      stage,
      module.UTF8ToString(module._hc_error()),
      { details: { nativeCode: code, nativeSubcode: module._hc_error_subcode() } }
    );
  };
  return {
    getSrgbProfile() {
      if (srgbProfile) return srgbProfile.slice();
      const size = allocate(4);
      let pointer = 0;
      try {
        pointer = module._hc_srgb_profile(size);
        if (!pointer) throw nativeError("color");
        srgbProfile = module.HEAPU8.slice(pointer, pointer + (module.HEAPU32[size / 4] ?? 0));
        return srgbProfile.slice();
      } finally {
        if (pointer) module._free(pointer);
        release(size);
      }
    },
    get activeAllocations() {
      return allocations;
    },
    decode(bytes, selection, maxPixels = 5e7, maxMemory = 384 * 1024 * 1024) {
      requireInteger(maxPixels, "maxPixels", 1, 4294967295);
      requireInteger(maxMemory, "maxMemory", 1, 1024 * 1024 * 1024);
      const input = allocate(bytes.length);
      let framePointer = 0;
      try {
        module.HEAPU8.set(bytes, input);
        framePointer = module._hc_decode(input, bytes.length, selection.item.id, maxPixels, maxMemory);
        if (!framePointer) throw nativeError("decode");
        const field = (n) => module._hc_frame(framePointer, n);
        const width = field(1);
        const height = field(2);
        const rowStrideBytes = field(3);
        const validBits = field(4);
        const storageBits = field(5);
        const channels = field(6);
        const size = rowStrideBytes * height;
        const pointer = field(0);
        if (!Number.isSafeInteger(size) || size > maxMemory || pointer + size > module.HEAPU8.length)
          throw new HeifError("DECODE_FAILED", "decode", "Native frame exceeds heap bounds");
        const plane = {
          kind: "integer",
          width,
          height,
          channels,
          rowStrideBytes,
          validBits,
          storageBits,
          alignment: "lsb",
          byteOrder: "little",
          bytes: module.HEAPU8.slice(pointer, pointer + size)
        };
        validatePlane(plane);
        if (width !== selection.displayWidth || height !== selection.displayHeight)
          throw new HeifError("CORRUPT_CONTAINER", "decode", "Container and decoder geometry disagree");
        return {
          plane,
          color: selection.color,
          alpha: channels === 4 ? field(7) ? "premultiplied" : "straight" : "none",
          geometry: { rotationCCW: 0 },
          transformsApplied: ["yuv-to-rgb", "geometry"]
        };
      } finally {
        if (framePointer) module._hc_frame_free(framePointer);
        release(input);
      }
    },
    convertIcc(profile, rgb) {
      if (rgb.length % 3 || !rgb.every(Number.isFinite))
        throw new HeifError("INVALID_INPUT", "color", "ICC input must contain finite RGB triples");
      if (profile.length > 8 * 1024 * 1024)
        throw new HeifError("COLOR_PROFILE_UNSUPPORTED", "color", "ICC profile exceeds limit");
      let p = 0;
      let i = 0;
      let o = 0;
      try {
        p = allocate(profile.length);
        i = allocate(rgb.byteLength);
        o = allocate(rgb.byteLength);
        module.HEAPU8.set(profile, p);
        module.HEAPF32.set(rgb, i / 4);
        if (!module._hc_icc(p, profile.length, i, o, rgb.length / 3)) throw nativeError("color");
        return module.HEAPF32.slice(o / 4, (o + rgb.byteLength) / 4);
      } finally {
        release(o);
        release(i);
        release(p);
      }
    },
    createIccTransform(profile) {
      if (profile.length > 8 * 1024 * 1024)
        throw new HeifError("COLOR_PROFILE_UNSUPPORTED", "color", "ICC profile exceeds limit");
      const input = allocate(profile.length);
      let transform = 0;
      let identity = false;
      let shaper;
      let byteShaper;
      let table = 0;
      let cardPointer = 0;
      let referencePointer = 0;
      try {
        module.HEAPU8.set(profile, input);
        identity = module._hc_icc_is_srgb(input, profile.length) === 1;
        transform = module._hc_icc_create(input, profile.length);
        if (!transform) throw nativeError("color");
        if (!identity) {
          const floats = 9 + 3 * 4097;
          table = allocate(floats * 4);
          if (module._hc_icc_shaper(input, profile.length, table)) {
            const tables = module.HEAPF32.slice(table / 4, table / 4 + floats);
            const convert = createShaper(tables);
            const card = new Float32Array(5 ** 3 * 3);
            let at = 0;
            for (let r = 0; r <= 4; r++)
              for (let g = 0; g <= 4; g++)
                for (let b = 0; b <= 4; b++) {
                  card[at++] = r / 4;
                  card[at++] = g / 4;
                  card[at++] = b / 4;
                }
            cardPointer = allocate(card.byteLength);
            referencePointer = allocate(card.byteLength);
            module.HEAPF32.set(card, cardPointer / 4);
            module._hc_icc_apply(transform, cardPointer, referencePointer, card.length / 3);
            const candidate = convert(card);
            let matches = true;
            for (let i = 0; i < card.length; i++)
              if (Math.abs((candidate[i] ?? 0) - (module.HEAPF32[referencePointer / 4 + i] ?? 0)) > 1 / 255)
                matches = false;
            if (matches) {
              shaper = convert;
              byteShaper = createByteShaper(tables);
            }
          }
        }
      } catch (error) {
        if (transform) module._hc_icc_free(transform);
        throw error;
      } finally {
        release(referencePointer);
        release(cardPointer);
        release(table);
        release(input);
      }
      let closed = false;
      allocations++;
      return {
        backend: identity ? "identity" : shaper ? "matrix-shaper" : "lcms",
        ...byteShaper ? {
          convertRgb8(rgb) {
            if (closed) throw new HeifError("RESOURCE_DISPOSED", "color", "ICC transform disposed");
            if (rgb.length % 3)
              throw new HeifError("INVALID_INPUT", "color", "ICC input must contain RGB triples");
            return byteShaper(rgb);
          }
        } : {},
        convert(rgb) {
          if (closed) throw new HeifError("RESOURCE_DISPOSED", "color", "ICC transform disposed");
          if (rgb.length % 3 || !rgb.every(Number.isFinite))
            throw new HeifError("INVALID_INPUT", "color", "ICC input must contain finite RGB triples");
          if (identity) return rgb.slice();
          if (shaper && rgb.every((value) => value >= 0 && value <= 1)) return shaper(rgb);
          let i = 0;
          let o = 0;
          try {
            i = allocate(rgb.byteLength);
            o = allocate(rgb.byteLength);
            module.HEAPF32.set(rgb, i / 4);
            module._hc_icc_apply(transform, i, o, rgb.length / 3);
            return module.HEAPF32.slice(o / 4, (o + rgb.byteLength) / 4);
          } finally {
            release(o);
            release(i);
          }
        },
        dispose() {
          if (closed) return;
          closed = true;
          module._hc_icc_free(transform);
          allocations--;
        }
      };
    },
    encodeJpeg(rgb, width, height, quality, subsampling, progressive) {
      requireInteger(width, "width", 1, 65535);
      requireInteger(height, "height", 1, 65535);
      requireInteger(quality, "quality", 1, 100);
      if (rgb.length !== width * height * 3 || !["420", "444"].includes(subsampling))
        throw new HeifError(
          "INVALID_INPUT",
          "encode",
          "JPEG dimensions or sampling do not match input pixels"
        );
      let p = 0;
      let s = 0;
      let output = 0;
      try {
        p = allocate(rgb.length);
        s = allocate(4);
        module.HEAPU8.set(rgb, p);
        output = module._hc_jpeg(
          p,
          width,
          height,
          quality,
          subsampling === "444" ? 444 : 420,
          progressive ? 1 : 0,
          s
        );
        if (!output) throw nativeError("encode");
        return module.HEAPU8.slice(output, output + (module.HEAPU32[s / 4] ?? 0));
      } finally {
        if (output) module._free(output);
        release(s);
        release(p);
      }
    }
  };
}

// packages/color/src/gain-map.ts
var unsupported = (message) => {
  throw new HeifError("GAIN_MAP_UNSUPPORTED", "color", message);
};
function parseIsoGainMetadata(bytes) {
  if (bytes.length < 22) unsupported("Truncated ISO gain metadata");
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.length);
  if (view.getUint8(0) !== 0 || view.getUint16(1) !== 0 || view.getUint16(3) !== 0)
    unsupported("Unknown ISO tmap metadata version");
  const flags = view.getUint8(5);
  if (flags & 63) unsupported("Reserved ISO gain metadata flags");
  const channels = flags & 128 ? 3 : 1;
  const useBaseColorSpace = (flags & 64) !== 0;
  if (bytes.length !== 22 + channels * 40) unsupported("Invalid ISO gain metadata length");
  let p = 6;
  const rational = (signed = false) => {
    const n = signed ? view.getInt32(p) : view.getUint32(p);
    const d = view.getUint32(p + 4);
    p += 8;
    if (!d) unsupported("Zero gain metadata denominator");
    return n / d;
  };
  const baseHeadroom = rational();
  const alternateHeadroom = rational();
  const min = [];
  const max = [];
  const gamma = [];
  const baseOffset = [];
  const alternateOffset = [];
  for (let c = 0; c < channels; c++) {
    min.push(rational(true));
    max.push(rational(true));
    gamma.push(rational());
    baseOffset.push(rational(true));
    alternateOffset.push(rational(true));
  }
  if (baseHeadroom < 0 || alternateHeadroom < 0 || baseHeadroom === alternateHeadroom || [...min, ...max, ...baseOffset, ...alternateOffset].some((v) => Math.abs(v) > 32) || gamma.some((v) => v <= 0 || v > 16) || min.some((v, c) => v > (max[c] ?? -Infinity)))
    unsupported("Invalid or excessive ISO gain parameters");
  if (channels === 1)
    for (const values of [min, max, gamma, baseOffset, alternateOffset]) {
      values.push(values[0] ?? 0, values[0] ?? 0);
    }
  return {
    channels,
    useBaseColorSpace,
    baseHeadroom,
    alternateHeadroom,
    min,
    max,
    gamma,
    baseOffset,
    alternateOffset
  };
}
function reconstructGain(base, encoded, channel, metadata, weight = 1) {
  const exponent = 1 / (metadata.gamma[channel] ?? 1);
  const logGain = (metadata.min[channel] ?? 0) + ((metadata.max[channel] ?? 0) - (metadata.min[channel] ?? 0)) * Math.max(0, Math.min(1, encoded)) ** exponent;
  return (base + (metadata.baseOffset[channel] ?? 0)) * 2 ** (weight * logGain) - (metadata.alternateOffset[channel] ?? 0);
}
function createGainSampler(gain, width, height) {
  const p = gain.frame.plane;
  validatePlane(p);
  if (Math.abs(p.width / p.height - width / height) > 0.01)
    unsupported("Base and gain display geometry are incompatible");
  const view = new DataView(p.bytes.buffer, p.bytes.byteOffset, p.bytes.byteLength);
  const maximum = 2 ** p.validBits - 1;
  const sample = (x, y, c) => {
    const offset = y * p.rowStrideBytes + (x * p.channels + (gain.metadata.channels === 1 ? 0 : c)) * (p.storageBits / 8);
    let v = p.storageBits === 8 ? view.getUint8(offset) : view.getUint16(offset, p.byteOrder === "little");
    if (p.alignment === "msb") v >>>= p.storageBits - p.validBits;
    return v / maximum;
  };
  return (x, y, c) => {
    const sx = Math.max(0, Math.min(p.width - 1, (x + 0.5) * p.width / width - 0.5));
    const sy = Math.max(0, Math.min(p.height - 1, (y + 0.5) * p.height / height - 0.5));
    const x0 = Math.floor(sx);
    const y0 = Math.floor(sy);
    const x1 = Math.min(x0 + 1, p.width - 1);
    const y1 = Math.min(y0 + 1, p.height - 1);
    const fx = sx - x0;
    const fy = sy - y0;
    return (sample(x0, y0, c) * (1 - fx) + sample(x1, y0, c) * fx) * (1 - fy) + (sample(x0, y1, c) * (1 - fx) + sample(x1, y1, c) * fx) * fy;
  };
}

// packages/color/src/lut.ts
function invalid(message) {
  throw new HeifError("COLOR_PROFILE_UNSUPPORTED", "color", message);
}
function parseCube(text) {
  if (text.length > 16 * 1024 * 1024) invalid("LUT exceeds size limit");
  let size = 0;
  let domainMin = [0, 0, 0];
  let domainMax = [1, 1, 1];
  const values = [];
  const seen = /* @__PURE__ */ new Set();
  for (const raw of text.split(/\r?\n/)) {
    const line = raw.replace(/#.*/, "").trim();
    if (!line) continue;
    if (line.startsWith("TITLE ")) {
      if (!/^TITLE\s+"[^"\r\n]*"$/.test(line)) invalid("Invalid LUT title");
      continue;
    }
    const parts = line.split(/\s+/);
    const command = parts[0] ?? "";
    if (["LUT_3D_SIZE", "DOMAIN_MIN", "DOMAIN_MAX"].includes(command)) {
      if (seen.has(command) || values.length) invalid("Repeated or misplaced LUT header");
      seen.add(command);
      const numbers = parts.slice(1).map(Number);
      if (!numbers.every(Number.isFinite)) invalid("Non-finite LUT header");
      if (command === "LUT_3D_SIZE") {
        if (numbers.length !== 1 || !Number.isInteger(numbers[0]) || (numbers[0] ?? 0) < 2 || (numbers[0] ?? 0) > 65)
          invalid("LUT dimension must be from 2 to 65");
        size = numbers[0] ?? 0;
      } else {
        if (numbers.length !== 3) invalid("LUT domain must have three values");
        if (command === "DOMAIN_MIN") domainMin = numbers;
        else domainMax = numbers;
      }
    } else {
      if (!size || parts.length !== 3) invalid("Unsupported LUT instruction or missing size");
      const numbers = parts.map(Number);
      if (!numbers.every((v) => Number.isFinite(v) && Math.abs(v) <= 65504))
        invalid("LUT samples must be finite bounded numbers");
      values.push(...numbers);
      if (values.length > size ** 3 * 3) invalid("LUT sample count exceeds declared size");
    }
  }
  if (!size || values.length !== size ** 3 * 3 || domainMin.some((v, c) => v >= (domainMax[c] ?? -Infinity)))
    invalid("LUT dimensions or domain are inconsistent");
  return { size, domainMin, domainMax, values: new Float32Array(values) };
}
function sampleCube(cube, input, method) {
  const coords = [0, 1, 2].map(
    (c) => Math.max(
      0,
      Math.min(
        cube.size - 1,
        ((input[c] ?? 0) - (cube.domainMin[c] ?? 0)) / ((cube.domainMax[c] ?? 1) - (cube.domainMin[c] ?? 0)) * (cube.size - 1)
      )
    )
  );
  const lower = coords.map((v) => Math.min(cube.size - 2, Math.floor(v)));
  const fraction = coords.map((v, c) => v - (lower[c] ?? 0));
  const read = (corner, c) => cube.values[(((lower[2] ?? 0) + (corner[2] ?? 0)) * cube.size ** 2 + ((lower[1] ?? 0) + (corner[1] ?? 0)) * cube.size + (lower[0] ?? 0) + (corner[0] ?? 0)) * 3 + c] ?? 0;
  const result = [0, 0, 0];
  if (method === "trilinear") {
    for (let b = 0; b < 2; b++)
      for (let g = 0; g < 2; g++)
        for (let r = 0; r < 2; r++) {
          const corner = [r, g, b];
          const weight = corner.reduce((w, v, c) => w * (v ? fraction[c] ?? 0 : 1 - (fraction[c] ?? 0)), 1);
          for (let c = 0; c < 3; c++) result[c] = (result[c] ?? 0) + read(corner, c) * weight;
        }
  } else if (method === "tetrahedral") {
    const axes = [0, 1, 2].sort((a, b) => (fraction[b] ?? 0) - (fraction[a] ?? 0));
    const first = [0, 0, 0];
    first[axes[0] ?? 0] = 1;
    const second = [...first];
    second[axes[1] ?? 1] = 1;
    const f0 = fraction[axes[0] ?? 0] ?? 0;
    const f1 = fraction[axes[1] ?? 1] ?? 0;
    const f2 = fraction[axes[2] ?? 2] ?? 0;
    for (let c = 0; c < 3; c++)
      result[c] = read([0, 0, 0], c) * (1 - f0) + read(first, c) * (f0 - f1) + read(second, c) * (f1 - f2) + read([1, 1, 1], c) * f2;
  } else invalid("Unknown LUT interpolation");
  return result;
}

// packages/color/src/transfer.ts
var srgbToLinear = (v) => v <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4;
var linearToSrgb = (v) => v <= 31308e-7 ? 12.92 * v : 1.055 * v ** (1 / 2.4) - 0.055;
function pqEotf(n) {
  if (!Number.isFinite(n) || n < 0 || n > 1)
    throw new HeifError("INVALID_INPUT", "color", "PQ code value must be between zero and one");
  const p = n ** (32 / 2523);
  return 1e4 * (Math.max(p - 3424 / 4096, 0) / (2413 / 128 - 2392 / 128 * p)) ** (16384 / 2610);
}
function hlgInverseOetf(n) {
  if (!Number.isFinite(n) || n < 0 || n > 1)
    throw new HeifError("INVALID_INPUT", "color", "HLG code value must be between zero and one");
  const a = 0.17883277;
  const b = 1 - 4 * a;
  const c = 0.5 - a * Math.log(4 * a);
  return n <= 0.5 ? n * n / 3 : (Math.exp((n - c) / a) + b) / 12;
}
function toneMapLuminance(nits, peak, white) {
  const knee = 0.75;
  const y = Math.max(nits, 0) / white;
  const maximum = peak / white;
  if (y <= knee) return Math.min(y, 1);
  if (maximum <= knee) return Math.min(y, 1);
  const denominator = 1 - Math.exp(-(maximum - knee) / (1 - knee));
  return Math.min(1, knee + (1 - knee) * (1 - Math.exp(-(y - knee) / (1 - knee))) / denominator);
}

// packages/color/src/srgb-tables.ts
var decode = new Float32Array(4097);
var encode2 = new Float32Array(65537);
for (let i = 0; i < decode.length; i++) decode[i] = srgbToLinear(i / (decode.length - 1));
for (let i = 0; i < encode2.length; i++) encode2[i] = linearToSrgb(i / (encode2.length - 1));
var lookup = (table, value) => {
  const x = value * (table.length - 1);
  const i = Math.min(table.length - 2, Math.floor(x));
  const f = x - i;
  return (table[i] ?? 0) * (1 - f) + (table[i + 1] ?? 0) * f;
};
var decodeSrgb = (value) => value >= 0 && value <= 1 ? lookup(decode, value) : srgbToLinear(value);
var encodeSrgb = (value) => value >= 0 && value <= 1 ? lookup(encode2, value) : linearToSrgb(value);

// packages/color/src/process.ts
var matrices = {
  1: [1, 0, 0, 0, 1, 0, 0, 0, 1],
  12: [1.224745, -0.224904, 0, -0.042058, 1.042081, 0, -0.019642, -0.078655, 1.098537],
  9: [1.660491, -0.587641, -0.07285, -0.12455, 1.1329, -8349e-6, -0.018151, -0.100579, 1.11873]
};
function processColor(frame2, iccEngine, options = {}, hasGainMap = false, gain) {
  const source2 = options.color?.source;
  const icc = source2?.kind === "icc" ? source2.profile : source2 && source2.kind !== "auto" ? void 0 : frame2.color.icc;
  const transform = icc && iccEngine?.createIccTransform ? iccEngine.createIccTransform(icc) : void 0;
  const byteTransform = transform?.convertRgb8?.bind(transform);
  try {
    return processColorImpl(
      frame2,
      transform ? {
        convertIcc: (_profile, rgb) => transform.convert(rgb),
        ...byteTransform ? { convertRgb8: (_profile, rgb) => byteTransform(rgb) } : {}
      } : iccEngine,
      options,
      hasGainMap,
      gain
    );
  } finally {
    transform?.dispose();
  }
}
function processColorImpl(frame2, iccEngine, options, hasGainMap, gain) {
  if (options.color?.toneMap?.method !== void 0 && options.color.toneMap.method !== "global-knee")
    throw new HeifError("INVALID_INPUT", "color", "Unknown tone mapping method");
  if (options.color?.unknownColor !== void 0 && !["assume-srgb", "error"].includes(options.color.unknownColor))
    throw new HeifError("INVALID_INPUT", "color", "Unknown color fallback strategy");
  if (options.color?.sdrStrategy !== void 0 && !["prefer-author-base", "remap"].includes(options.color.sdrStrategy))
    throw new HeifError("INVALID_INPUT", "color", "Unknown SDR strategy");
  if (options.resize?.fit !== void 0 && options.resize.fit !== "inside")
    throw new HeifError("INVALID_INPUT", "color", "Unknown resize fit");
  validatePlane(frame2.plane);
  if (hasGainMap && options.color?.sdrStrategy === "remap" && !gain)
    throw new HeifError(
      "GAIN_MAP_UNSUPPORTED",
      "color",
      "Gain-map reconstruction requires validated format parameters"
    );
  const source2 = options.color?.source;
  if (source2?.kind === "log" && source2.profile.type !== "lut")
    throw new HeifError(
      "COLOR_PROFILE_UNSUPPORTED",
      "color",
      "Log requires a validated profile or explicitly declared LUT"
    );
  const log = source2?.kind === "log" && source2.profile.type === "lut" ? source2.profile : void 0;
  if (log && (log.outputColor.transfer === "log" || log.outputColor.whitePoint !== "D65" || log.inputColor.whitePoint !== "D65" || log.outputColor.range.some((v) => !Number.isFinite(v)) || log.outputColor.range[0] >= log.outputColor.range[1] || log.inputColor.range[0] >= log.inputColor.range[1] || log.inputColor.range.some((v) => !Number.isFinite(v))))
    throw new HeifError("COLOR_PROFILE_UNSUPPORTED", "color", "Invalid LUT declared color domains");
  if (log?.role === "display-transform" && log.outputColor.domain !== "display")
    throw new HeifError("COLOR_PROFILE_UNSUPPORTED", "color", "Display LUT output must be display referred");
  if (log?.role === "inverse-log" && (log.outputColor.domain !== "scene" || log.outputColor.transfer !== "linear"))
    throw new HeifError("COLOR_PROFILE_UNSUPPORTED", "color", "Inverse Log LUT output must be scene linear");
  const cube = log ? parseCube(log.cube) : void 0;
  const icc = source2?.kind === "icc" ? source2.profile : source2?.kind === "cicp" || log ? void 0 : frame2.color.icc;
  const cicp = source2?.kind === "cicp" ? source2 : log ? {
    primaries: log.outputColor.primaries === "srgb" ? 1 : log.outputColor.primaries === "display-p3" ? 12 : 9,
    transfer: log.outputColor.transfer === "linear" ? 8 : log.outputColor.transfer === "srgb" ? 13 : log.outputColor.transfer === "pq" ? 16 : 18,
    matrix: 0,
    fullRange: true
  } : frame2.color.cicp;
  if (icc && (cicp?.transfer === 16 || cicp?.transfer === 18))
    throw new HeifError(
      "COLOR_METADATA_CONFLICT",
      "color",
      "ICC and HDR CICP need an explicit source selection"
    );
  if (!icc && !cicp && options.color?.unknownColor === "error")
    throw new HeifError("COLOR_PROFILE_REQUIRED", "color", "Source color is unspecified");
  if (icc && !iccEngine)
    throw new HeifError("COLOR_PROFILE_UNSUPPORTED", "color", "ICC transform engine is unavailable");
  const transfer = icc ? 13 : cicp?.transfer ?? 13;
  const matrix = matrices[icc ? 1 : cicp?.primaries ?? 1];
  if (!matrix || ![1, 6, 8, 13, 14, 15, 16, 18].includes(transfer))
    throw new HeifError("COLOR_PROFILE_UNSUPPORTED", "color", "Unsupported CICP primaries or transfer");
  if (gain && (!gain.metadata.useBaseColorSpace || gain.metadata.baseHeadroom !== 0 || icc && gain.metadata.channels !== 1))
    throw new HeifError(
      "GAIN_MAP_UNSUPPORTED",
      "color",
      "Only SDR base gain maps in the base color space are validated; ICC requires scalar gain"
    );
  const gainSample = gain ? createGainSampler(gain, frame2.plane.width, frame2.plane.height) : void 0;
  const hdr = transfer === 16 || transfer === 18 || !!gain || log?.role === "inverse-log";
  const white = options.color?.toneMap?.referenceWhiteNits ?? 203;
  const peak = options.color?.toneMap?.sourcePeakNits ?? (gain ? white * 2 ** gain.metadata.alternateHeadroom : log?.role === "inverse-log" ? white * log.outputColor.range[1] : 1e3);
  const hlgPeak = options.color?.toneMap?.hlgDisplayPeakNits ?? 1e3;
  if (![white, peak, hlgPeak].every((v) => Number.isFinite(v) && v > 0 && v <= 1e4) || peak < white)
    throw new HeifError("INVALID_INPUT", "color", "Invalid HDR reference white or peak luminance");
  const background = options.background ?? [255, 255, 255];
  if (background.length !== 3 || !background.every((v) => Number.isFinite(v) && v >= 0 && v <= 255))
    throw new HeifError(
      "INVALID_INPUT",
      "color",
      "Background must contain three sRGB values from zero to 255"
    );
  const bg = background.map((v) => decodeSrgb(v / 255));
  let scale = 1;
  if (options.resize) {
    const maxW = requireInteger(options.resize.maxWidth, "maxWidth", 1, 65535);
    const maxH = requireInteger(options.resize.maxHeight, "maxHeight", 1, 65535);
    scale = Math.min(
      maxW / frame2.plane.width,
      maxH / frame2.plane.height,
      options.resize.allowUpscale ? Infinity : 1
    );
  }
  const width = Math.max(1, Math.round(frame2.plane.width * scale));
  const height = Math.max(1, Math.round(frame2.plane.height * scale));
  const rgb = new Uint8Array(width * height * 3);
  const p = frame2.plane;
  const view = new DataView(p.bytes.buffer, p.bytes.byteOffset, p.bytes.byteLength);
  const maximum = 2 ** p.validBits - 1;
  const convertRgb8 = icc && p.channels === 3 && p.storageBits === 8 && p.validBits === 8 ? iccEngine?.convertRgb8 : void 0;
  const sample = (x, y, c) => {
    const offset = y * p.rowStrideBytes + (x * p.channels + c) * (p.storageBits / 8);
    let value = p.storageBits === 8 ? view.getUint8(offset) : view.getUint16(offset, p.byteOrder === "little");
    if (p.alignment === "msb") value >>>= p.storageBits - p.validBits;
    return value / maximum;
  };
  if (!log && !hdr && p.channels === 3 && width === p.width && height === p.height && (icc || transfer === 13 && cicp?.primaries === 1)) {
    for (let y = 0; y < height; y++) {
      let output;
      if (icc && convertRgb8)
        output = convertRgb8(icc, p.bytes.subarray(y * p.rowStrideBytes, y * p.rowStrideBytes + width * 3));
      else {
        const raw = new Float32Array(width * 3);
        for (let x = 0; x < width; x++) for (let c = 0; c < 3; c++) raw[x * 3 + c] = sample(x, y, c);
        output = icc ? iccEngine?.convertIcc(icc, raw) ?? raw : raw;
      }
      for (let x = 0; x < width; x++) {
        let r = output[x * 3] ?? 0;
        let g = output[x * 3 + 1] ?? 0;
        let b = output[x * 3 + 2] ?? 0;
        if (r < 0 || r > 1 || g < 0 || g > 1 || b < 0 || b > 1) {
          const linear = [decodeSrgb(r), decodeSrgb(g), decodeSrgb(b)];
          const neutral = Math.max(
            0,
            Math.min(1, 0.2126 * (linear[0] ?? 0) + 0.7152 * (linear[1] ?? 0) + 0.0722 * (linear[2] ?? 0))
          );
          let compression = 1;
          for (const value of linear)
            if (value > 1) compression = Math.min(compression, (1 - neutral) / (value - neutral));
            else if (value < 0) compression = Math.min(compression, neutral / (neutral - value));
          r = encodeSrgb(neutral + ((linear[0] ?? 0) - neutral) * compression);
          g = encodeSrgb(neutral + ((linear[1] ?? 0) - neutral) * compression);
          b = encodeSrgb(neutral + ((linear[2] ?? 0) - neutral) * compression);
        }
        rgb[(y * width + x) * 3] = Math.round(Math.max(0, Math.min(1, r)) * 255);
        rgb[(y * width + x) * 3 + 1] = Math.round(Math.max(0, Math.min(1, g)) * 255);
        rgb[(y * width + x) * 3 + 2] = Math.round(Math.max(0, Math.min(1, b)) * 255);
      }
    }
    return {
      width,
      height,
      rgb,
      report: {
        sourceKind: hasGainMap ? "gain-map" : "sdr",
        sourceRepresentation: hasGainMap ? "author-sdr-base" : "selected",
        outputSpace: "srgb",
        path: [icc ? "lcms-icc-to-srgb" : "srgb-pass-through", "gamut-compression", "quantize8"],
        toneMapped: false,
        gainMapApplied: false,
        assumptions: []
      }
    };
  }
  const cache = /* @__PURE__ */ new Map();
  const row = (y) => {
    const cached = cache.get(y);
    if (cached) return cached;
    const raw = new Float32Array(p.width * 3);
    const alphas = new Float32Array(p.width);
    for (let x = 0; x < p.width; x++) {
      const alpha = p.channels === 4 ? sample(x, y, 3) : 1;
      alphas[x] = alpha;
      for (let c = 0; c < 3; c++)
        raw[x * 3 + c] = frame2.alpha === "premultiplied" ? alpha ? sample(x, y, c) / alpha : 0 : sample(x, y, c);
    }
    const converted = icc ? iccEngine?.convertIcc(icc, raw) ?? raw : raw;
    if (log && cube)
      for (let x = 0; x < p.width; x++) {
        const input = [0, 1, 2].map(
          (c) => (raw[x * 3 + c] ?? 0) * (log.inputColor.range[1] - log.inputColor.range[0]) + log.inputColor.range[0]
        );
        const output = sampleCube(cube, input, log.interpolation);
        for (let c = 0; c < 3; c++) converted[x * 3 + c] = output[c] ?? 0;
      }
    const result = new Float32Array(p.width * 3);
    if (!hdr && !log && p.channels === 3 && (icc || transfer === 13 && (!cicp || cicp.primaries === 1))) {
      for (let x = 0; x < p.width; x++) {
        let r = decodeSrgb(converted[x * 3] ?? 0);
        let g = decodeSrgb(converted[x * 3 + 1] ?? 0);
        let b = decodeSrgb(converted[x * 3 + 2] ?? 0);
        if (r < 0 || r > 1 || g < 0 || g > 1 || b < 0 || b > 1) {
          const neutral = Math.max(0, Math.min(1, 0.2126 * r + 0.7152 * g + 0.0722 * b));
          let compression = 1;
          for (const value of [r, g, b])
            if (value > 1) compression = Math.min(compression, (1 - neutral) / (value - neutral));
            else if (value < 0) compression = Math.min(compression, neutral / (neutral - value));
          r = neutral + (r - neutral) * compression;
          g = neutral + (g - neutral) * compression;
          b = neutral + (b - neutral) * compression;
        }
        result[x * 3] = r;
        result[x * 3 + 1] = g;
        result[x * 3 + 2] = b;
      }
      if (cache.size >= 2) cache.delete(cache.keys().next().value);
      cache.set(y, result);
      return result;
    }
    for (let x = 0; x < p.width; x++) {
      const v = [0, 0, 0];
      for (let c = 0; c < 3; c++) {
        const n = converted[x * 3 + c] ?? 0;
        v[c] = transfer === 16 ? pqEotf(n) : transfer === 18 ? hlgInverseOetf(n) : transfer === 8 ? n : transfer === 13 ? decodeSrgb(n) : n < 0.081 ? n / 4.5 : ((n + 0.099) / 1.099) ** (1 / 0.45);
      }
      if (transfer === 18) {
        const luma = Math.max(0, 0.2627 * (v[0] ?? 0) + 0.678 * (v[1] ?? 0) + 0.0593 * (v[2] ?? 0));
        const gain2 = hlgPeak * luma ** (1.2 + 0.42 * Math.log10(hlgPeak / 1e3) - 1);
        for (let c = 0; c < 3; c++) v[c] = (v[c] ?? 0) * gain2;
      }
      if (log?.role === "inverse-log") for (let c = 0; c < 3; c++) v[c] = (v[c] ?? 0) * white;
      if (gain && gainSample)
        for (let c = 0; c < 3; c++)
          v[c] = reconstructGain(v[c] ?? 0, gainSample(x, y, c), c, gain.metadata) * white;
      const convertedLinear = [0, 0, 0];
      for (let c = 0; c < 3; c++)
        convertedLinear[c] = (matrix[c * 3] ?? 0) * (v[0] ?? 0) + (matrix[c * 3 + 1] ?? 0) * (v[1] ?? 0) + (matrix[c * 3 + 2] ?? 0) * (v[2] ?? 0);
      if (hdr) {
        const y2 = Math.max(
          0,
          0.2126 * (convertedLinear[0] ?? 0) + 0.7152 * (convertedLinear[1] ?? 0) + 0.0722 * (convertedLinear[2] ?? 0)
        );
        const gain2 = y2 > 0 ? toneMapLuminance(y2, transfer === 18 ? hlgPeak : peak, white) / y2 : 0;
        for (let c = 0; c < 3; c++) convertedLinear[c] = (convertedLinear[c] ?? 0) * gain2;
      }
      const neutral = Math.min(
        1,
        Math.max(
          0,
          0.2126 * (convertedLinear[0] ?? 0) + 0.7152 * (convertedLinear[1] ?? 0) + 0.0722 * (convertedLinear[2] ?? 0)
        )
      );
      let compression = 1;
      for (const value of convertedLinear)
        if (value > 1) compression = Math.min(compression, (1 - neutral) / (value - neutral));
        else if (value < 0) compression = Math.min(compression, neutral / (neutral - value));
      const alpha = alphas[x] ?? 1;
      for (let c = 0; c < 3; c++)
        result[x * 3 + c] = (neutral + ((convertedLinear[c] ?? 0) - neutral) * compression) * alpha + (bg[c] ?? 1) * (1 - alpha);
    }
    if (cache.size >= 2) cache.delete(cache.keys().next().value);
    cache.set(y, result);
    return result;
  };
  if (scale < 1) {
    const reducedRows = /* @__PURE__ */ new Map();
    const reducedRow = (y) => {
      const cached = reducedRows.get(y);
      if (cached) return cached;
      const source3 = row(y);
      const output = new Float32Array(width * 3);
      const ratio2 = p.width / width;
      for (let x = 0; x < width; x++) {
        const left = x * ratio2;
        const right = (x + 1) * ratio2;
        for (let sx = Math.floor(left); sx < Math.min(p.width, Math.ceil(right)); sx++) {
          const weight = (Math.min(right, sx + 1) - Math.max(left, sx)) / ratio2;
          for (let c = 0; c < 3; c++)
            output[x * 3 + c] = (output[x * 3 + c] ?? 0) + (source3[sx * 3 + c] ?? 0) * weight;
        }
      }
      if (reducedRows.size >= 2) reducedRows.delete(reducedRows.keys().next().value);
      reducedRows.set(y, output);
      return output;
    };
    const ratio = p.height / height;
    for (let y = 0; y < height; y++) {
      const top = y * ratio;
      const bottom = (y + 1) * ratio;
      const accumulated = new Float32Array(width * 3);
      for (let sy = Math.floor(top); sy < Math.min(p.height, Math.ceil(bottom)); sy++) {
        const weight = (Math.min(bottom, sy + 1) - Math.max(top, sy)) / ratio;
        const values = reducedRow(sy);
        for (let i = 0; i < values.length; i++)
          accumulated[i] = (accumulated[i] ?? 0) + (values[i] ?? 0) * weight;
      }
      for (let i = 0; i < accumulated.length; i++)
        rgb[y * width * 3 + i] = Math.round(Math.max(0, Math.min(1, encodeSrgb(accumulated[i] ?? 0))) * 255);
    }
  } else
    for (let y = 0; y < height; y++) {
      const sy = Math.max(0, Math.min(p.height - 1, (y + 0.5) * p.height / height - 0.5));
      const y0 = Math.floor(sy);
      const fy = sy - y0;
      const a = row(y0);
      const b = row(Math.min(p.height - 1, y0 + 1));
      for (let x = 0; x < width; x++) {
        const sx = Math.max(0, Math.min(p.width - 1, (x + 0.5) * p.width / width - 0.5));
        const x0 = Math.floor(sx);
        const x1 = Math.min(p.width - 1, x0 + 1);
        const fx = sx - x0;
        for (let c = 0; c < 3; c++) {
          const av = (a[x0 * 3 + c] ?? 0) * (1 - fx) + (a[x1 * 3 + c] ?? 0) * fx;
          const bv = (b[x0 * 3 + c] ?? 0) * (1 - fx) + (b[x1 * 3 + c] ?? 0) * fx;
          const value = Math.max(0, Math.min(1, encodeSrgb(av * (1 - fy) + bv * fy)));
          rgb[(y * width + x) * 3 + c] = Math.round(value * 255);
        }
      }
    }
  return {
    width,
    height,
    rgb,
    report: {
      sourceKind: log ? "log" : hasGainMap ? "gain-map" : hdr ? transfer === 16 ? "pq" : "hlg" : "sdr",
      sourceRepresentation: gain ? "iso-tmap-remap" : hasGainMap ? "author-sdr-base" : "selected",
      outputSpace: "srgb",
      path: [
        log ? `cube-${log.interpolation}-${log.role}` : icc ? "lcms-icc-to-srgb" : "cicp-to-linear-srgb",
        ...gain ? ["iso-v0-gain-reconstruction"] : [],
        ...hdr ? ["global-knee"] : [],
        "linear-alpha",
        scale < 1 ? "linear-area-resize" : "linear-bilinear-resize",
        "srgb-oetf",
        "quantize8"
      ],
      toneMapped: hdr,
      gainMapApplied: !!gain,
      assumptions: !icc && !cicp ? ["Unspecified source assumed sRGB"] : hdr ? ["Peak luminance defaults used unless overridden"] : [],
      ...hdr ? { referenceWhiteNits: white, sourcePeakNits: transfer === 18 ? hlgPeak : peak } : {}
    }
  };
}

// packages/container/src/reader.ts
function corrupt(message, details = {}) {
  throw new HeifError("CORRUPT_CONTAINER", "inspect", message, { details });
}
var ByteReader = class {
  constructor(bytes, start = 0, end = bytes.byteLength) {
    this.bytes = bytes;
    this.end = end;
    this.position = start;
    if (!Number.isSafeInteger(start) || !Number.isSafeInteger(end) || start < 0 || end < start || end > bytes.byteLength)
      corrupt("Invalid byte range");
  }
  bytes;
  end;
  position;
  get remaining() {
    return this.end - this.position;
  }
  take(size) {
    if (!Number.isSafeInteger(size) || size < 0 || size > this.remaining)
      corrupt("Unexpected end of box", { offset: this.position, size });
    const value = this.bytes.subarray(this.position, this.position + size);
    this.position += size;
    return value;
  }
  uint(size) {
    if (!Number.isInteger(size) || size < 0 || size > 8) corrupt("Invalid integer field size");
    let result = 0n;
    for (const byte of this.take(size)) result = result << 8n | BigInt(byte);
    if (result > BigInt(Number.MAX_SAFE_INTEGER)) corrupt("Integer exceeds safe offset range");
    return Number(result);
  }
  text(size) {
    return String.fromCharCode(...this.take(size));
  }
  zeroString() {
    const start = this.position;
    let size = 0;
    while (this.remaining > 0) {
      if (this.uint(1) === 0) return new TextDecoder().decode(this.bytes.subarray(start, this.position - 1));
      if (++size > 4096) corrupt("Item string exceeds limit");
    }
    return corrupt("Unterminated item string");
  }
};
var BoxReader = class {
  constructor(bytes, maxBoxes = 1e4) {
    this.bytes = bytes;
    this.maxBoxes = maxBoxes;
  }
  bytes;
  maxBoxes;
  count = 0;
  *boxes(start, end, depth = 0) {
    if (depth > 16) corrupt("Box nesting exceeds limit");
    const reader = new ByteReader(this.bytes, start, end);
    while (reader.remaining > 0) {
      if (reader.remaining < 8) corrupt("Truncated box header");
      if (++this.count > this.maxBoxes) corrupt("Box count exceeds limit");
      const offset = reader.position;
      let size = reader.uint(4);
      const type = reader.text(4);
      if (size === 1) size = reader.uint(8);
      else if (size === 0) size = end - offset;
      if (type === "uuid") reader.take(16);
      const payload = reader.position;
      if (size < payload - offset || size > end - offset)
        corrupt("Invalid box size", { box: type, offset, size });
      yield { type, start: offset, payload, end: offset + size };
      reader.position = offset + size;
    }
  }
  reader(box, skip = 0) {
    return new ByteReader(this.bytes, box.payload + skip, box.end);
  }
};

// packages/container/src/properties.ts
function parseProperty(type, raw) {
  const reader = new ByteReader(raw);
  const base = { type, raw };
  switch (type) {
    case "clap": {
      if (raw.length !== 32) corrupt("Invalid clean aperture size");
      const view = new DataView(raw.buffer, raw.byteOffset, raw.length);
      const rational = (offset, signed = false) => {
        const denominator = view.getUint32(offset + 4);
        if (!denominator) corrupt("Zero aperture denominator");
        return (signed ? view.getInt32(offset) : view.getUint32(offset)) / denominator;
      };
      return {
        ...base,
        aperture: {
          width: rational(0),
          height: rational(8),
          horizontalOffset: rational(16, true),
          verticalOffset: rational(24, true)
        }
      };
    }
    case "ispe":
      reader.take(4);
      return { ...base, width: reader.uint(4), height: reader.uint(4) };
    case "pixi": {
      reader.take(4);
      const count2 = reader.uint(1);
      if (count2 < 1 || count2 > 4) corrupt("Invalid pixel channel count");
      return { ...base, bits: [...reader.take(count2)] };
    }
    case "colr": {
      const colourType = reader.text(4);
      if (colourType === "nclx")
        return {
          ...base,
          cicp: {
            primaries: reader.uint(2),
            transfer: reader.uint(2),
            matrix: reader.uint(2),
            fullRange: (reader.uint(1) & 128) !== 0
          }
        };
      if (colourType === "prof" || colourType === "rICC") {
        if (reader.remaining > 8 * 1024 * 1024) corrupt("ICC profile exceeds metadata limit");
        return { ...base, icc: reader.take(reader.remaining) };
      }
      return base;
    }
    case "hvcC":
      reader.take(16);
      return {
        ...base,
        chromaFormat: reader.uint(1) & 3,
        lumaBits: 8 + (reader.uint(1) & 7),
        chromaBits: 8 + (reader.uint(1) & 7)
      };
    case "irot":
      return { ...base, rotationCCW: reader.uint(1) & 3 };
    case "imir":
      return { ...base, mirrorAxis: reader.uint(1) & 1 };
    case "auxC":
      reader.take(4);
      return { ...base, auxType: reader.zeroString() };
    default:
      return base;
  }
}

// packages/container/src/parser.ts
function parseHeif(bytes) {
  const boxes = new BoxReader(bytes);
  const top = [...boxes.boxes(0, bytes.length)];
  const ftyp = top.find((box) => box.type === "ftyp");
  const meta = top.find((box) => box.type === "meta");
  if (!ftyp || !meta)
    throw new HeifError("UNSUPPORTED_CONTAINER", "inspect", "HEIF ftyp and meta boxes are required");
  const brandReader = boxes.reader(ftyp);
  const brands = [brandReader.text(4)];
  brandReader.take(4);
  while (brandReader.remaining) brands.push(brandReader.text(4));
  const children = [...boxes.boxes(meta.payload + 4, meta.end, 1)];
  const items = /* @__PURE__ */ new Map();
  const references = [];
  const properties = [];
  const associations = [];
  let primaryId = 0;
  let idat;
  for (const box of children) {
    const r = boxes.reader(box);
    if (box.type === "pitm") {
      const version = r.uint(1);
      r.take(3);
      primaryId = r.uint(version === 0 ? 2 : 4);
    }
    if (box.type === "idat") idat = box;
    if (box.type === "iinf") {
      const version = r.uint(1);
      r.take(3);
      const count2 = r.uint(version === 0 ? 2 : 4);
      if (count2 > 4096) corrupt("Item count exceeds limit");
      for (const entry of boxes.boxes(r.position, box.end, 2)) {
        if (entry.type !== "infe") continue;
        const e = boxes.reader(entry);
        const version2 = e.uint(1);
        e.take(3);
        if (version2 !== 2 && version2 !== 3) corrupt("Unsupported infe version");
        const id = e.uint(version2 === 2 ? 2 : 4);
        const protection = e.uint(2);
        if (protection !== 0)
          throw new HeifError("UNSUPPORTED_CONTAINER", "inspect", "Encrypted items are unsupported");
        const type = e.text(4);
        const name = e.zeroString();
        const contentType = type === "mime" ? e.zeroString() : void 0;
        if (!id || items.has(id)) corrupt("Duplicate or zero item ID");
        items.set(id, {
          id,
          type,
          name,
          ...contentType === void 0 ? {} : { contentType },
          properties: [],
          extents: [],
          constructionMethod: 0,
          dataReferenceIndex: 0
        });
      }
      if (items.size !== count2) corrupt("Item count differs from iinf entries");
    }
    if (box.type === "iprp")
      for (const child of boxes.boxes(box.payload, box.end, 2)) {
        if (child.type === "ipco")
          for (const property of boxes.boxes(child.payload, child.end, 3))
            properties.push(parseProperty(property.type, bytes.subarray(property.payload, property.end)));
        if (child.type === "ipma") {
          const a = boxes.reader(child);
          const version = a.uint(1);
          const flags = a.uint(3);
          const count2 = a.uint(4);
          if (count2 > 4096) corrupt("Association item count exceeds limit");
          for (let n = 0; n < count2; n++) {
            const id = a.uint(version === 0 ? 2 : 4);
            const length = a.uint(1);
            for (let i = 0; i < length; i++) {
              const wide = (flags & 1) !== 0;
              const value = a.uint(wide ? 2 : 1);
              const mask = wide ? 32768 : 128;
              associations.push({ id, index: value & mask - 1, essential: (value & mask) !== 0 });
            }
          }
        }
      }
    if (box.type === "iref") {
      const version = r.uint(1);
      r.take(3);
      if (version > 1) corrupt("Unsupported iref version");
      for (const reference of boxes.boxes(r.position, box.end, 2)) {
        const e = boxes.reader(reference);
        const from = e.uint(version === 0 ? 2 : 4);
        const count2 = e.uint(2);
        const to = [];
        if (count2 + references.reduce((n, ref) => n + ref.to.length, 0) > 16384)
          corrupt("Reference edges exceed limit");
        for (let i = 0; i < count2; i++) to.push(e.uint(version === 0 ? 2 : 4));
        references.push({ type: reference.type, from, to });
      }
    }
  }
  for (const box of children.filter((box2) => box2.type === "iloc")) {
    const r = boxes.reader(box);
    const version = r.uint(1);
    r.take(3);
    if (version > 2) corrupt("Unsupported iloc version");
    const sizes2 = r.uint(1);
    const sizes22 = r.uint(1);
    const offsetSize = sizes2 >> 4;
    const lengthSize = sizes2 & 15;
    const baseSize = sizes22 >> 4;
    const indexSize = version > 0 ? sizes22 & 15 : 0;
    const count2 = r.uint(version === 2 ? 4 : 2);
    if (count2 > 4096) corrupt("Location count exceeds limit");
    for (let i = 0; i < count2; i++) {
      const id = r.uint(version === 2 ? 4 : 2);
      const item = items.get(id);
      if (!item) corrupt("Location references missing item", { itemId: id });
      item.constructionMethod = version > 0 ? r.uint(2) & 15 : 0;
      item.dataReferenceIndex = r.uint(2);
      const base = r.uint(baseSize);
      const extentCount = r.uint(2);
      if (extentCount > 1024) corrupt("Extent count exceeds limit");
      for (let e = 0; e < extentCount; e++) {
        if (indexSize) r.uint(indexSize);
        const offset = base + r.uint(offsetSize);
        const length = r.uint(lengthSize);
        if (!Number.isSafeInteger(offset)) corrupt("Extent offset overflow");
        item.extents.push({ offset, length });
      }
    }
  }
  for (const association of associations) {
    const item = items.get(association.id);
    if (!item) corrupt("Association references missing item");
    if (association.index === 0) continue;
    const property = properties[association.index - 1];
    if (!property) corrupt("Property index exceeds ipco");
    item.properties.push({ ...property, essential: association.essential });
  }
  if (!items.has(primaryId)) corrupt("Primary image item is missing");
  for (const ref of references)
    if (!items.has(ref.from) || ref.to.some((id) => !items.has(id)))
      corrupt("Reference targets missing item");
  return {
    bytes,
    brands,
    primaryId,
    items,
    references,
    ...idat ? { idatStart: idat.payload, idatEnd: idat.end } : {}
  };
}
function readItem(graph, id, maxBytes = 32 * 1024 * 1024) {
  const item = graph.items.get(id);
  if (!item) corrupt("Item does not exist", { itemId: id });
  if (item.dataReferenceIndex !== 0 || item.constructionMethod > 1)
    throw new HeifError(
      "UNSUPPORTED_CONTAINER",
      "inspect",
      "External or item-relative extents are unsupported",
      { details: { itemId: id } }
    );
  const origin = item.constructionMethod === 1 ? graph.idatStart : 0;
  const end = item.constructionMethod === 1 ? graph.idatEnd : graph.bytes.length;
  if (origin === void 0 || end === void 0) corrupt("Item requires a missing idat");
  let size = 0;
  for (const extent of item.extents) {
    if (extent.length === 0 || extent.offset > end - origin || extent.length > end - origin - extent.offset)
      corrupt("Extent exceeds source range");
    size += extent.length;
    if (!Number.isSafeInteger(size) || size > maxBytes)
      throw new HeifError("INPUT_TOO_LARGE", "inspect", "Item payload exceeds read budget");
  }
  const output = new Uint8Array(size);
  let position = 0;
  for (const extent of item.extents) {
    output.set(
      graph.bytes.subarray(origin + extent.offset, origin + extent.offset + extent.length),
      position
    );
    position += extent.length;
  }
  return output;
}

// packages/container/src/grid-color.ts
function sameColor(a, b) {
  const x = a.cicp;
  const y = b.cicp;
  const sameCicp = x === y || !!x && !!y && x.primaries === y.primaries && x.transfer === y.transfer && x.matrix === y.matrix && x.fullRange === y.fullRange;
  const sameIcc = a.icc === b.icc || !!a.icc && !!b.icc && a.icc.length === b.icc.length && a.icc.every((v, i) => v === b.icc?.[i]);
  return sameCicp && sameIcc;
}
function resolveGridColor(graph, id) {
  const cache = /* @__PURE__ */ new Map();
  const resolve = (itemId) => {
    const cached = cache.get(itemId);
    if (cached) return cached;
    const item = graph.items.get(itemId);
    const icc = item?.properties.find((p) => p.icc)?.icc;
    const cicp = item?.properties.find((p) => p.cicp)?.cicp;
    let color = { ...icc ? { icc } : {}, ...cicp ? { cicp } : {} };
    if (!icc && !cicp && item?.type === "grid") {
      const children = graph.references.filter((r) => r.type === "dimg" && r.from === itemId).flatMap((r) => [...r.to]);
      const profiles = children.map(resolve);
      color = profiles[0] ?? {};
      if (profiles.some((profile) => !sameColor(color, profile)))
        throw new HeifError(
          "COLOR_METADATA_CONFLICT",
          "inspect",
          "Grid tile color declarations conflict or are partially missing",
          { details: { itemId } }
        );
    }
    cache.set(itemId, color);
    return color;
  };
  return resolve(id);
}

// packages/container/src/selection.ts
var supportedProperties = /* @__PURE__ */ new Set([
  "ispe",
  "pixi",
  "colr",
  "hvcC",
  "irot",
  "imir",
  "auxC",
  "clap",
  "clli",
  "mdcv"
]);
function selectImage(graph, id = graph.primaryId) {
  const item = graph.items.get(id);
  if (!item) corrupt("Selected image does not exist", { itemId: id });
  const heights = /* @__PURE__ */ new Map();
  const visit = (itemId, path) => {
    if (path.has(itemId) || path.size >= 16) corrupt("Cyclic or overly deep derived image");
    const cached = heights.get(itemId);
    if (cached !== void 0) {
      if (path.size + cached > 16) corrupt("Cyclic or overly deep derived image");
      return cached;
    }
    const dependency = graph.items.get(itemId);
    if (!dependency) corrupt("Missing image dependency");
    for (const property of dependency.properties)
      if (property.essential && !supportedProperties.has(property.type))
        throw new HeifError("UNSUPPORTED_ESSENTIAL_PROPERTY", "inspect", "Unknown required image property", {
          details: { itemId, property: property.type }
        });
    const next = new Set(path);
    next.add(itemId);
    let height2 = 1;
    for (const ref of graph.references.filter((r) => r.type === "dimg" && r.from === itemId))
      for (const child of ref.to) height2 = Math.max(height2, 1 + visit(child, next));
    if (path.size + height2 > 16) corrupt("Cyclic or overly deep derived image");
    heights.set(itemId, height2);
    return height2;
  };
  visit(id, /* @__PURE__ */ new Set());
  const dimensions = item.properties.find((p) => p.type === "ispe");
  let width = dimensions?.width ?? 0;
  let height = dimensions?.height ?? 0;
  const tileIds = graph.references.filter((r) => r.from === id && r.type === "dimg").flatMap((r) => [...r.to]);
  if (item.type === "grid") {
    const r = new ByteReader(readItem(graph, id));
    const version = r.uint(1);
    const flags = r.uint(1);
    const rows = r.uint(1) + 1;
    const columns = r.uint(1) + 1;
    if (version !== 0 || rows * columns !== tileIds.length || tileIds.length > 1024)
      corrupt("Invalid grid tile layout");
    const size = (flags & 1) !== 0 ? 4 : 2;
    const gridWidth = r.uint(size);
    const gridHeight = r.uint(size);
    if (width && width !== gridWidth || height && height !== gridHeight)
      corrupt("Grid dimensions conflict with ispe");
    width = gridWidth;
    height = gridHeight;
  }
  if (width <= 0 || height <= 0) corrupt("Image dimensions are missing or zero");
  const pixi = item.properties.find((p) => p.bits)?.bits;
  const codec2 = item.properties.find((p) => p.lumaBits) ?? graph.items.get(tileIds[0] ?? 0)?.properties.find((p) => p.lumaBits);
  const rotationCCW = item.properties.find((p) => p.rotationCCW !== void 0)?.rotationCCW ?? 0;
  const mirrorAxis = item.properties.find((p) => p.mirrorAxis !== void 0)?.mirrorAxis;
  const aperture = item.properties.find((p) => p.aperture)?.aperture;
  let displayWidth = width;
  let displayHeight = height;
  if (aperture) {
    const left = Math.floor((width - aperture.width) / 2 + aperture.horizontalOffset);
    const top = Math.round((height - aperture.height) / 2 + aperture.verticalOffset);
    displayWidth = Math.round(aperture.width);
    displayHeight = Math.round(aperture.height);
    if (left < 0 || top < 0 || displayWidth <= 0 || displayHeight <= 0 || left + displayWidth > width || top + displayHeight > height)
      corrupt("Clean aperture exceeds coded image bounds");
  }
  const hdrRepresentationIds = graph.references.filter((r) => r.type === "dimg" && r.to[0] === id && graph.items.get(r.from)?.type === "tmap").map((r) => r.from);
  const gainMapIds = [
    .../* @__PURE__ */ new Set([
      ...graph.references.filter(
        (r) => r.type === "auxl" && r.to.includes(id) && graph.items.get(r.from)?.properties.some((p) => p.auxType?.includes("hdrgainmap"))
      ).map((r) => r.from),
      ...graph.references.filter((r) => hdrRepresentationIds.includes(r.from) && r.type === "dimg").flatMap((r) => r.to.slice(1))
    ])
  ];
  return {
    item,
    width,
    height,
    displayWidth: rotationCCW % 2 ? displayHeight : displayWidth,
    displayHeight: rotationCCW % 2 ? displayWidth : displayHeight,
    bitDepth: pixi?.[0] ?? codec2?.lumaBits ?? null,
    geometry: { rotationCCW, ...mirrorAxis === void 0 ? {} : { mirrorAxis } },
    color: resolveGridColor(graph, id),
    tileIds,
    gainMapIds,
    hdrRepresentationIds
  };
}

// packages/metadata/src/entry-validation.ts
var typeSizes = [0, 1, 1, 2, 4, 8, 1, 1, 2, 4, 8, 4, 8];
function validEntry(entry, types, count2) {
  const size = typeSizes[entry.type];
  if (!size || !types.includes(entry.type) || !Number.isSafeInteger(entry.count) || entry.count < 1 || count2 !== void 0 && entry.count !== count2 || entry.data.length !== size * entry.count)
    return false;
  if (entry.type === 2 && (entry.data.at(-1) !== 0 || entry.data.subarray(0, -1).some((byte) => byte > 127)))
    return false;
  if (entry.type === 5 || entry.type === 10) {
    const view = new DataView(entry.data.buffer, entry.data.byteOffset, entry.data.length);
    for (let offset = 4; offset < entry.data.length; offset += 8) {
      const denominator = entry.type === 10 ? view.getInt32(offset, true) : view.getUint32(offset, true);
      if (denominator <= 0) return false;
    }
  }
  return true;
}
function rationalValues(entry) {
  const view = new DataView(entry.data.buffer, entry.data.byteOffset, entry.data.length);
  return Array.from(
    { length: entry.count },
    (_, i) => view.getUint32(i * 8, true) / view.getUint32(i * 8 + 4, true)
  );
}

// packages/metadata/src/tiff.ts
var sizes = [0, 1, 1, 2, 4, 8, 1, 1, 2, 4, 8, 4, 8];
function invalid2(message) {
  throw new HeifError("METADATA_INVALID", "metadata", message);
}
function parseTiff(bytes) {
  if (bytes.length > 8 * 1024 * 1024) invalid2("TIFF packet exceeds metadata limit");
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const little = bytes[0] === 73 && bytes[1] === 73;
  if (!little && !(bytes[0] === 77 && bytes[1] === 77)) invalid2("Invalid TIFF byte order");
  const bounds = (offset, size) => {
    if (!Number.isSafeInteger(offset) || !Number.isSafeInteger(size) || offset < 0 || size < 0 || offset > bytes.length - size)
      invalid2("TIFF field exceeds metadata bounds");
  };
  const u16 = (offset) => {
    bounds(offset, 2);
    return view.getUint16(offset, little);
  };
  const u32 = (offset) => {
    bounds(offset, 4);
    return view.getUint32(offset, little);
  };
  if (u16(2) !== 42) invalid2("Unsupported TIFF magic");
  const visited = /* @__PURE__ */ new Set();
  let total = 0;
  let copiedBytes = 0;
  const warnings = [];
  const readIfd = (offset, depth, strictDuplicates = false) => {
    if (!offset) return /* @__PURE__ */ new Map();
    if (visited.has(offset) || depth > 8) invalid2("Cyclic or overly deep TIFF directories");
    visited.add(offset);
    const count2 = u16(offset);
    total += count2;
    if (total > 4096) invalid2("TIFF tag count exceeds limit");
    bounds(offset + 2, count2 * 12 + 4);
    const entries = /* @__PURE__ */ new Map();
    const duplicates = /* @__PURE__ */ new Set();
    for (let i = 0; i < count2; i++) {
      const entry = offset + 2 + i * 12;
      const tag = u16(entry);
      const type = u16(entry + 2);
      const amount = u32(entry + 4);
      const unit = sizes[type];
      if (!unit) continue;
      const size = unit * amount;
      const start = size <= 4 ? entry + 8 : u32(entry + 8);
      bounds(start, size);
      if (size > 8 * 1024 * 1024) invalid2("TIFF value exceeds metadata limit");
      copiedBytes += size;
      if (copiedBytes > 8 * 1024 * 1024) invalid2("TIFF cumulative values exceed metadata limit");
      const data = bytes.slice(start, start + size);
      const word = type === 5 || type === 10 ? 4 : unit;
      if (!little && word > 1)
        for (let j = 0; j < data.length; j += word) data.subarray(j, j + word).reverse();
      if (duplicates.has(tag)) continue;
      if (entries.has(tag)) {
        if (strictDuplicates || tag === 34665 || tag === 34853)
          invalid2("Duplicate TIFF directory or GPS field");
        entries.delete(tag);
        duplicates.add(tag);
        warnings.push({
          code: "DUPLICATE_METADATA_FIELD",
          stage: "metadata",
          field: `0x${tag.toString(16)}`,
          message: "Ambiguous duplicate metadata field omitted"
        });
        continue;
      }
      entries.set(tag, { tag, type, count: amount, data });
    }
    const next = u32(offset + 2 + count2 * 12);
    if (next) readIfd(next, depth + 1);
    return entries;
  };
  const ifd0 = readIfd(u32(4), 0);
  const pointer = (tag) => {
    const entry = ifd0.get(tag);
    if (!entry) return 0;
    if (entry.type !== 4 || entry.count !== 1) invalid2("Invalid TIFF directory pointer");
    return new DataView(entry.data.buffer, entry.data.byteOffset, 4).getUint32(0, true);
  };
  const exif = readIfd(pointer(34665), 1);
  const gps = readIfd(pointer(34853), 1, true);
  return {
    ifd0,
    exif,
    gps,
    gpsStatus: gps.size ? validGps(gps) ? "present" : "invalid" : "absent",
    warnings
  };
}
function validGps(gps) {
  const ascii = /* @__PURE__ */ new Set([1, 3, 8, 9, 10, 12, 14, 16, 18, 19, 21, 23, 25, 29]);
  const triplets = /* @__PURE__ */ new Set([2, 4, 7, 20, 22]);
  for (const [tag, entry] of gps) {
    if (tag > 31) continue;
    const types = tag === 0 || tag === 5 ? [1] : tag === 27 || tag === 28 ? [2, 7] : tag === 30 ? [3] : ascii.has(tag) ? [2] : [5];
    const count2 = tag === 0 ? 4 : tag === 18 || tag === 27 || tag === 28 ? void 0 : tag === 29 ? 11 : ascii.has(tag) ? 2 : triplets.has(tag) ? 3 : 1;
    if (!validEntry(entry, types, count2)) return false;
  }
  const ref = (id, allowed2) => {
    const e = gps.get(id);
    return e?.type === 2 && e.count === 2 && e.data[1] === 0 && allowed2.includes(String.fromCharCode(e.data[0] ?? 0));
  };
  const coordinate = (id, max) => {
    const e = gps.get(id);
    if (!e || e.type !== 5 || e.count !== 3) return false;
    const values = rationalValues(e);
    return (values[1] ?? 60) < 60 && (values[2] ?? 60) < 60 && (values[0] ?? Infinity) + (values[1] ?? 0) / 60 + (values[2] ?? 0) / 3600 <= max;
  };
  if (!ref(1, "NS") || !ref(3, "EW") || !coordinate(2, 90) || !coordinate(4, 180)) return false;
  const altitude = gps.get(6);
  const altitudeRef = gps.get(5);
  if (Boolean(altitude) !== Boolean(altitudeRef) || altitudeRef && (altitudeRef.data[0] ?? 2) > 1)
    return false;
  for (const [value, reference, allowed2] of [
    [13, 12, "KMN"],
    [15, 14, "TM"],
    [17, 16, "TM"],
    [24, 23, "TM"],
    [26, 25, "KMN"]
  ]) {
    if (gps.has(value) !== gps.has(reference) || gps.has(value) && !ref(reference, allowed2)) return false;
    const entry = gps.get(value);
    if (entry && [15, 17, 24].includes(value) && (rationalValues(entry)[0] ?? 360) >= 360) return false;
  }
  if ((gps.has(20) || gps.has(19)) && (!ref(19, "NS") || !coordinate(20, 90))) return false;
  if ((gps.has(22) || gps.has(21)) && (!ref(21, "EW") || !coordinate(22, 180))) return false;
  if (gps.has(9) && !ref(9, "AV") || gps.has(10) && !ref(10, "23")) return false;
  const time = gps.get(7);
  if (time) {
    const [hour, minute, second] = rationalValues(time);
    if (hour === void 0 || minute === void 0 || second === void 0 || hour >= 24 || minute >= 60 || second >= 60)
      return false;
  }
  const date = gps.get(29);
  if (date) {
    const text = new TextDecoder().decode(date.data.subarray(0, -1));
    if (!/^\d{4}:\d{2}:\d{2}$/.test(text)) return false;
    const [year = 0, month = 0, day = 0] = text.split(":").map(Number);
    const leap = year % 4 === 0 && (year % 100 !== 0 || year % 400 === 0);
    const days = [31, leap ? 29 : 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31];
    if (year < 1 || month < 1 || month > 12 || day < 1 || day > (days[month - 1] ?? 0)) return false;
  }
  const differential = gps.get(30);
  if (differential && new DataView(differential.data.buffer, differential.data.byteOffset).getUint16(0, true) > 1)
    return false;
  return true;
}

// packages/metadata/src/xmp.ts
var import_saxes = __toESM(require_saxes(), 1);
function xmpCoordinate(value) {
  const match = /^(\d+(?:\.\d+)?),(\d+(?:\.\d+)?)(?:,(\d+(?:\.\d+)?))?([NSEW])$/.exec(value.trim());
  if (!match) return NaN;
  return (Number(match[1]) + Number(match[2]) / 60 + Number(match[3] ?? 0) / 3600) * ("SW".includes(match[4] ?? "") ? -1 : 1);
}
var namespaces = {
  "http://ns.adobe.com/exif/1.0/": "exif",
  "http://ns.adobe.com/tiff/1.0/": "tiff",
  "http://ns.adobe.com/xap/1.0/": "xmp",
  "http://purl.org/dc/elements/1.1/": "dc"
};
var allowed = /* @__PURE__ */ new Set([
  "xmp:CreateDate",
  "xmp:ModifyDate",
  "xmp:MetadataDate",
  "dc:title",
  "dc:creator",
  "dc:rights",
  "exif:DateTimeOriginal",
  "exif:GPSLatitude",
  "exif:GPSLongitude",
  "exif:GPSAltitude",
  "exif:GPSAltitudeRef",
  "exif:GPSTimeStamp",
  "exif:GPSDateStamp",
  "exif:GPSMapDatum",
  "exif:GPSImgDirection",
  "exif:GPSImgDirectionRef",
  "tiff:Orientation",
  "tiff:ImageWidth",
  "tiff:ImageLength",
  "exif:PixelXDimension",
  "exif:PixelYDimension"
]);
function parseXmp(xml) {
  if (xml.length > 128 * 1024) invalid2("XMP packet exceeds limit");
  const fields = {};
  const stack = [];
  let nodes = 0;
  const parser = new import_saxes.SaxesParser({ xmlns: true });
  const assign = (name, value) => {
    if (!allowed.has(name)) return;
    if (value.length > 8192) invalid2("XMP field exceeds limit");
    if (fields[name] !== void 0 && fields[name] !== value) invalid2("Conflicting duplicate XMP field");
    fields[name] = value;
  };
  parser.on("doctype", () => invalid2("XMP DTD and external entities are unsupported"));
  parser.on("error", () => invalid2("Malformed XMP XML"));
  parser.on("opentag", (tag) => {
    if (stack.length >= 16 || ++nodes > 4096) invalid2("XMP nesting or node count exceeds limit");
    const prefix = namespaces[tag.uri];
    const name = prefix ? `${prefix}:${tag.local}` : void 0;
    stack.push({ ...name ? { name } : {}, text: "" });
    for (const attribute of Object.values(tag.attributes)) {
      const prefix2 = namespaces[attribute.uri];
      if (prefix2) assign(`${prefix2}:${attribute.local}`, attribute.value);
    }
  });
  parser.on("text", (text) => {
    for (const entry of stack) if (entry.name && allowed.has(entry.name)) entry.text += text;
  });
  parser.on("cdata", (text) => {
    for (const entry of stack) if (entry.name && allowed.has(entry.name)) entry.text += text;
  });
  parser.on("closetag", () => {
    const entry = stack.pop();
    if (entry?.name) assign(entry.name, entry.text.trim());
  });
  parser.write(xml).close();
  const lat = fields["exif:GPSLatitude"];
  const lon = fields["exif:GPSLongitude"];
  const valid = (value, maximum, refs) => {
    if (!value) return false;
    const match = /^(\d+(?:\.\d+)?),(\d+(?:\.\d+)?)(?:,(\d+(?:\.\d+)?))?([NSEW])$/.exec(value.trim());
    if (!match || !refs.includes(match[4] ?? "")) return false;
    const deg = Number(match[1]);
    const minutes = Number(match[2]);
    const seconds = Number(match[3] ?? 0);
    return minutes < 60 && seconds < 60 && deg + minutes / 60 + seconds / 3600 <= maximum;
  };
  const gps = Object.keys(fields).some((key) => key.startsWith("exif:GPS"));
  return {
    fields,
    gpsStatus: !gps ? "absent" : valid(lat, 90, "NS") && valid(lon, 180, "EW") ? "present" : "invalid"
  };
}
function serializeXmp(source2, width, height, preserveGps) {
  const fields = {
    ...source2.fields,
    "tiff:Orientation": "1",
    "tiff:ImageWidth": String(width),
    "tiff:ImageLength": String(height),
    "exif:PixelXDimension": String(width),
    "exif:PixelYDimension": String(height)
  };
  const escapeXml = (value) => value.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;").replace(/\r/g, "&#13;").replace(/\n/g, "&#10;").replace(/\t/g, "&#9;");
  const attributes = Object.entries(fields).filter(
    ([name]) => allowed.has(name) && (!name.startsWith("exif:GPS") || preserveGps && source2.gpsStatus === "present")
  ).map(([name, value]) => `${name}="${escapeXml(value)}"`).join(" ");
  return `<x:xmpmeta xmlns:x="adobe:ns:meta/"><rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"><rdf:Description xmlns:exif="http://ns.adobe.com/exif/1.0/" xmlns:tiff="http://ns.adobe.com/tiff/1.0/" xmlns:xmp="http://ns.adobe.com/xap/1.0/" xmlns:dc="http://purl.org/dc/elements/1.1/" ${attributes}/></rdf:RDF></x:xmpmeta>`;
}

// packages/metadata/src/read-heif.ts
function readMetadata(graph, imageId) {
  const ids = [
    ...new Set(
      graph.references.filter((ref) => ref.type === "cdsc" && ref.to.includes(imageId)).map((ref) => ref.from)
    )
  ];
  const exifItems = ids.map((id) => graph.items.get(id)).filter((item2) => item2?.type === "Exif");
  const item = exifItems.length === 1 ? exifItems[0] : void 0;
  let parsed = {
    ifd0: /* @__PURE__ */ new Map(),
    exif: /* @__PURE__ */ new Map(),
    gps: /* @__PURE__ */ new Map(),
    gpsStatus: "absent",
    warnings: []
  };
  const warnings = [];
  let damaged = false;
  if (exifItems.length > 1) {
    damaged = true;
    warnings.push({
      code: "EXIF_AMBIGUOUS",
      stage: "metadata",
      message: "Multiple associated Exif items were omitted; GPS presence cannot be determined"
    });
  }
  if (item) {
    try {
      const payload = readItem(graph, item.id, 8 * 1024 * 1024);
      if (payload.length < 12) invalid2("Truncated HEIF Exif item");
      const offset = 4 + new DataView(payload.buffer, payload.byteOffset, payload.length).getUint32(0);
      if (offset >= payload.length) invalid2("HEIF Exif offset exceeds item");
      parsed = parseTiff(payload.subarray(offset));
    } catch {
      damaged = true;
      warnings.push({
        code: "EXIF_INVALID",
        stage: "metadata",
        message: "Invalid Exif was omitted; GPS presence cannot be determined"
      });
    }
  }
  let xmp;
  for (const id of ids) {
    if (graph.items.get(id)?.contentType !== "application/rdf+xml") continue;
    try {
      if (xmp) invalid2("Multiple associated XMP packets are unsupported");
      xmp = parseXmp(new TextDecoder("utf-8", { fatal: true }).decode(readItem(graph, id, 128 * 1024)));
    } catch {
      damaged = true;
      xmp = void 0;
      warnings.push({
        code: "XMP_INVALID",
        stage: "metadata",
        message: "Invalid XMP was omitted; GPS presence cannot be determined"
      });
      break;
    }
  }
  const statuses = [parsed.gpsStatus, xmp?.gpsStatus];
  if (parsed.gps.size && parsed.gpsStatus === "present" && xmp?.gpsStatus === "present") {
    const coordinate = (tag, ref) => {
      const entry = parsed.gps.get(tag);
      if (!entry) return NaN;
      const view = new DataView(entry.data.buffer, entry.data.byteOffset, entry.data.length);
      const value = view.getUint32(0, true) / view.getUint32(4, true) + view.getUint32(8, true) / view.getUint32(12, true) / 60 + view.getUint32(16, true) / view.getUint32(20, true) / 3600;
      return value * ("SW".includes(String.fromCharCode(parsed.gps.get(ref)?.data[0] ?? 0)) ? -1 : 1);
    };
    if (Math.abs(coordinate(2, 1) - xmpCoordinate(xmp.fields["exif:GPSLatitude"] ?? "")) > 1e-7 || Math.abs(coordinate(4, 3) - xmpCoordinate(xmp.fields["exif:GPSLongitude"] ?? "")) > 1e-7) {
      damaged = true;
      warnings.push({
        code: "GPS_CONFLICT",
        stage: "metadata",
        message: "Exif and XMP location fields disagree and cannot be preserved together"
      });
    }
  }
  const gpsStatus = damaged || statuses.includes("invalid") ? "invalid" : statuses.includes("present") ? "present" : "absent";
  return { ...parsed, ...xmp ? { xmp } : {}, gpsStatus, warnings: [...parsed.warnings, ...warnings] };
}

// packages/metadata/src/rebuild.ts
var names = /* @__PURE__ */ new Map([
  [271, "Make"],
  [272, "Model"],
  [306, "DateTime"],
  [33432, "Copyright"],
  [36867, "DateTimeOriginal"],
  [36868, "DateTimeDigitized"],
  [36880, "OffsetTime"],
  [36881, "OffsetTimeOriginal"],
  [36882, "OffsetTimeDigitized"],
  [33434, "ExposureTime"],
  [33437, "FNumber"],
  [34855, "ISO"],
  [37377, "ShutterSpeedValue"],
  [37378, "ApertureValue"],
  [37380, "ExposureBiasValue"],
  [37383, "MeteringMode"],
  [37385, "Flash"],
  [37386, "FocalLength"],
  [37520, "SubSecTime"],
  [37521, "SubSecTimeOriginal"],
  [37522, "SubSecTimeDigitized"],
  [41989, "FocalLengthIn35mmFormat"],
  [42034, "LensSpecification"],
  [42035, "LensMake"],
  [42036, "LensModel"],
  [315, "Artist"],
  [270, "ImageDescription"]
]);
var asciiTags = /* @__PURE__ */ new Set([
  271,
  272,
  306,
  33432,
  36867,
  36868,
  36880,
  36881,
  36882,
  37520,
  37521,
  37522,
  42035,
  42036,
  315,
  270
]);
var rationalTags = /* @__PURE__ */ new Set([33434, 33437, 37378, 37386, 42034]);
var signedRationalTags = /* @__PURE__ */ new Set([37377, 37380]);
function validExifEntry(entry) {
  if (asciiTags.has(entry.tag)) return validEntry(entry, [2]);
  if (rationalTags.has(entry.tag)) return validEntry(entry, [5], entry.tag === 42034 ? 4 : 1);
  if (signedRationalTags.has(entry.tag)) return validEntry(entry, [10], 1);
  return validEntry(entry, [3], 1);
}
function prepareMetadata(source2, width, height, policy = {}) {
  requireInteger(width, "width", 1, 65535);
  requireInteger(height, "height", 1, 65535);
  for (const [value, allowed2] of [
    [policy.mode, ["preserve-compatible", "strip"]],
    [policy.gps, ["preserve", "strip"]],
    [policy.failureMode, ["best-effort", "required"]]
  ])
    if (value !== void 0 && !allowed2.includes(value))
      throw new HeifError("INVALID_INPUT", "metadata", "Unknown metadata policy");
  if (policy.mode === "strip" && policy.gps === "preserve")
    throw new HeifError("INVALID_INPUT", "metadata", "strip metadata conflicts with preserve GPS");
  if (policy.mode === "strip" && policy.requiredTags?.length)
    throw new HeifError("INVALID_INPUT", "metadata", "strip metadata conflicts with required tags");
  const fields = [];
  const ifd0 = /* @__PURE__ */ new Map();
  const exif = /* @__PURE__ */ new Map();
  const gps = /* @__PURE__ */ new Map();
  for (const [sourceIfd, target] of [
    [source2.ifd0, ifd0],
    [source2.exif, exif]
  ])
    for (const [tag, entry] of sourceIfd) {
      if (tag === 34665 || tag === 34853) continue;
      const name = names.get(tag);
      const allowed2 = name && policy.mode !== "strip" && (![315, 270].includes(tag) || policy.extraAllowedTags?.includes(name));
      const valid = !name || validExifEntry(entry);
      if (allowed2 && valid) {
        target.set(tag, entry);
        fields.push({ tag: name, status: "preserved" });
      } else
        fields.push({
          tag: name ?? `0x${tag.toString(16)}`,
          status: valid ? "removed" : "invalid",
          reason: "Field is not allowed or safe for relocation"
        });
    }
  if (policy.gps === "preserve" && source2.gpsStatus === "present")
    for (const [tag, entry] of source2.gps) {
      if (tag <= 31) gps.set(tag, entry);
    }
  let gpsStatus = source2.gpsStatus === "absent" ? "absent" : policy.gps !== "preserve" ? "stripped" : source2.gpsStatus === "invalid" ? "invalid" : "preserved";
  let xmp;
  if (source2.xmp && policy.mode !== "strip") {
    const safe = Object.fromEntries(
      Object.entries(source2.xmp.fields).filter(
        ([name]) => !name.startsWith("dc:") || policy.extraAllowedTags?.includes(name)
      )
    );
    for (const name of Object.keys(source2.xmp.fields))
      fields.push({
        tag: name,
        status: [
          "tiff:Orientation",
          "tiff:ImageWidth",
          "tiff:ImageLength",
          "exif:PixelXDimension",
          "exif:PixelYDimension"
        ].includes(name) ? "rewritten" : name.startsWith("exif:GPS") ? policy.gps === "preserve" && source2.gpsStatus === "present" ? "preserved" : "removed" : Object.hasOwn(safe, name) ? "preserved" : "removed"
      });
    xmp = serializeXmp(
      { ...source2.xmp, fields: safe },
      width,
      height,
      policy.gps === "preserve" && source2.gpsStatus === "present"
    );
    if (new TextEncoder().encode(xmp).length + 29 > 65533) {
      xmp = void 0;
      for (let i = 0; i < fields.length; i++)
        if (fields[i]?.tag.includes(":"))
          fields[i] = {
            tag: fields[i]?.tag ?? "",
            status: "removed",
            reason: "XMP exceeds JPEG APP1 capacity"
          };
    }
  }
  for (const tag of ["Orientation", "ColorSpace", "PixelXDimension", "PixelYDimension"])
    fields.push({ tag, status: "rewritten" });
  const missingRequired = [...policy.requiredTags ?? []].filter(
    (name) => !fields.some((field) => field.tag === name && ["preserved", "rewritten"].includes(field.status))
  );
  if (policy.gps === "preserve" && source2.gpsStatus === "invalid") missingRequired.push("GPS");
  if (policy.gps === "preserve" && source2.gpsStatus === "present" && !gps.size && !xmp)
    missingRequired.push("GPS");
  if (policy.extraAllowedTags?.some(
    (tag) => ![...names.values(), "dc:title", "dc:creator", "dc:rights"].includes(tag)
  ))
    throw new HeifError("INVALID_INPUT", "metadata", "Unknown metadata whitelist field");
  const scalar = (tag, value, type) => {
    const data = new Uint8Array(type === 3 ? 2 : 4);
    const view2 = new DataView(data.buffer);
    if (type === 3) view2.setUint16(0, value, true);
    else view2.setUint32(0, value, true);
    return { tag, type, count: 1, data };
  };
  ifd0.set(274, scalar(274, 1, 3));
  exif.set(40961, scalar(40961, 1, 3));
  exif.set(40962, scalar(40962, width, 4));
  exif.set(40963, scalar(40963, height, 4));
  ifd0.set(34665, scalar(34665, 0, 4));
  if (gps.size) ifd0.set(34853, scalar(34853, 0, 4));
  const directories = [ifd0, exif, gps];
  const measure = () => 8 + directories.reduce(
    (total, directory) => total + (directory.size ? 2 + directory.size * 12 + 4 : 0) + [...directory.values()].reduce(
      (n, entry) => n + (entry.data.length > 4 ? entry.data.length + entry.data.length % 2 : 0),
      0
    ),
    0
  );
  const candidates = [ifd0, exif].flatMap(
    (directory) => [...directory.values()].filter((entry) => names.has(entry.tag)).map((entry) => ({ directory, entry, name: names.get(entry.tag) ?? "" }))
  ).sort(
    (a, b) => Number(policy.requiredTags?.includes(a.name) ?? false) - Number(policy.requiredTags?.includes(b.name) ?? false) || Number(![270, 315].includes(a.entry.tag)) - Number(![270, 315].includes(b.entry.tag)) || b.entry.data.length - a.entry.data.length
  );
  for (const { directory, entry, name } of candidates) {
    if (measure() + 6 <= 65533) break;
    if (policy.failureMode === "required" && policy.requiredTags?.includes(name)) continue;
    directory.delete(entry.tag);
    const fieldIndex = fields.findIndex((field) => field.tag === name && field.status === "preserved");
    if (fieldIndex >= 0)
      fields[fieldIndex] = {
        tag: name,
        status: "not-representable",
        reason: "EXIF exceeds JPEG APP1 capacity"
      };
    if (policy.requiredTags?.includes(name) && !missingRequired.includes(name)) missingRequired.push(name);
  }
  if (measure() + 6 > 65533 && policy.failureMode !== "required" && gps.size) {
    gps.clear();
    ifd0.delete(34853);
    if (!xmp || source2.xmp?.gpsStatus !== "present") {
      gpsStatus = "invalid";
      if (!missingRequired.includes("GPS")) missingRequired.push("GPS");
    }
    fields.push({ tag: "GPS", status: "not-representable", reason: "EXIF exceeds JPEG APP1 capacity" });
  }
  if (policy.failureMode === "required" && missingRequired.length)
    throw new HeifError(
      "METADATA_PRESERVATION_FAILED",
      "metadata",
      "Required metadata could not be preserved",
      { details: { count: missingRequired.length } }
    );
  const offsets = [];
  let length = 8;
  for (const directory of directories) {
    offsets.push(directory.size ? length : 0);
    if (directory.size) length += 2 + directory.size * 12 + 4;
  }
  for (const directory of directories)
    for (const entry of directory.values())
      if (entry.data.length > 4) length += entry.data.length + entry.data.length % 2;
  if (length + 6 > 65533)
    throw new HeifError(
      "METADATA_PRESERVATION_FAILED",
      "metadata",
      "Rebuilt Exif exceeds JPEG APP1 capacity"
    );
  const tiff = new Uint8Array(length);
  const view = new DataView(tiff.buffer);
  tiff.set([73, 73, 42, 0, 8, 0, 0, 0]);
  let dataOffset = 8 + directories.reduce((n, d) => n + (d.size ? 2 + d.size * 12 + 4 : 0), 0);
  for (let d = 0; d < directories.length; d++) {
    const directory = directories[d];
    const start = offsets[d];
    if (!directory?.size || !start) continue;
    view.setUint16(start, directory.size, true);
    let i = 0;
    for (const [tag, entry] of [...directory].sort(([a], [b]) => a - b)) {
      const offset = start + 2 + i++ * 12;
      view.setUint16(offset, tag, true);
      view.setUint16(offset + 2, entry.type, true);
      view.setUint32(offset + 4, entry.count, true);
      if (tag === 34665) view.setUint32(offset + 8, offsets[1] ?? 0, true);
      else if (tag === 34853) view.setUint32(offset + 8, offsets[2] ?? 0, true);
      else if (entry.data.length <= 4) tiff.set(entry.data, offset + 8);
      else {
        view.setUint32(offset + 8, dataOffset, true);
        tiff.set(entry.data, dataOffset);
        dataOffset += entry.data.length + entry.data.length % 2;
      }
    }
  }
  return {
    tiff,
    ...xmp ? { xmp } : {},
    report: {
      fields,
      gps: missingRequired.includes("GPS") && gpsStatus === "preserved" ? "invalid" : gpsStatus,
      missingRequired,
      exifBytes: tiff.length + 6,
      xmpBytes: xmp ? new TextEncoder().encode(xmp).length + 29 : 0,
      iccBytes: 0
    }
  };
}

// packages/jpeg/src/markers.ts
var failure = () => {
  throw new HeifError("ENCODE_FAILED", "encode", "Invalid or truncated JPEG structure");
};
var xmpPrefix = new TextEncoder().encode("http://ns.adobe.com/xap/1.0/\0");
var iccPrefix = new TextEncoder().encode("ICC_PROFILE\0");
function readJpeg(bytes) {
  if (bytes[0] !== 255 || bytes[1] !== 216) failure();
  let p = 2;
  let width = 0;
  let height = 0;
  let exif;
  let xmp;
  const iccChunks = /* @__PURE__ */ new Map();
  let iccCount = 0;
  let scan = false;
  let sawScan = false;
  const components = /* @__PURE__ */ new Set();
  while (p < bytes.length) {
    if (scan) {
      while (p < bytes.length && bytes[p] !== 255) p++;
      if (p >= bytes.length) failure();
      let next = p + 1;
      while (bytes[next] === 255) next++;
      const marker2 = bytes[next];
      if (marker2 === 0 || marker2 !== void 0 && marker2 >= 208 && marker2 <= 215) {
        p = next + 1;
        continue;
      }
      scan = false;
    }
    if (bytes[p++] !== 255) failure();
    while (bytes[p] === 255) p++;
    const marker = bytes[p++];
    if (marker === 217) {
      if (!width || !height || !sawScan || p !== bytes.length) failure();
      let icc;
      if (iccCount) {
        if (iccChunks.size !== iccCount) failure();
        const size2 = [...iccChunks.values()].reduce((n, chunk) => n + chunk.length, 0);
        if (size2 > 8 * 1024 * 1024) failure();
        icc = new Uint8Array(size2);
        let offset = 0;
        for (let i = 1; i <= iccCount; i++) {
          const chunk = iccChunks.get(i) ?? failure();
          icc.set(chunk, offset);
          offset += chunk.length;
        }
      }
      return { width, height, ...exif ? { exif } : {}, ...xmp ? { xmp } : {}, ...icc ? { icc } : {} };
    }
    if (marker === void 0 || marker === 0 || marker === 216) failure();
    const size = (bytes[p] ?? 0) << 8 | (bytes[p + 1] ?? 0);
    if (size < 2 || p > bytes.length - size) failure();
    if ([192, 193, 194].includes(marker ?? 0)) {
      const count2 = bytes[p + 7] ?? 0;
      if (width || height || bytes[p + 2] !== 8 || ![1, 3].includes(count2) || size !== 8 + count2 * 3)
        failure();
      height = (bytes[p + 3] ?? 0) << 8 | (bytes[p + 4] ?? 0);
      width = (bytes[p + 5] ?? 0) << 8 | (bytes[p + 6] ?? 0);
      for (let i = 0; i < count2; i++) components.add(bytes[p + 8 + i * 3] ?? -1);
      if (!width || !height || components.size !== count2) failure();
    }
    if (marker === 225 && size >= 8 && String.fromCharCode(...bytes.subarray(p + 2, p + 8)) === "Exif\0\0") {
      if (exif) failure();
      exif = bytes.slice(p + 8, p + size);
    }
    if (marker === 218) {
      const count2 = bytes[p + 2] ?? 0;
      if (!components.size || !count2 || count2 > components.size || size !== 6 + 2 * count2) failure();
      const ids = /* @__PURE__ */ new Set();
      for (let i = 0; i < count2; i++) ids.add(bytes[p + 3 + i * 2] ?? -1);
      if (ids.size !== count2 || [...ids].some((id) => !components.has(id))) failure();
      scan = true;
      sawScan = true;
    }
    if (marker === 226 && size >= 16 && iccPrefix.every((v, i) => bytes[p + 2 + i] === v)) {
      const sequence = bytes[p + 14] ?? 0;
      const count2 = bytes[p + 15] ?? 0;
      if (!sequence || !count2 || sequence > count2 || iccCount && count2 !== iccCount || iccChunks.has(sequence))
        failure();
      iccCount = count2;
      iccChunks.set(sequence, bytes.slice(p + 16, p + size));
    }
    if (marker === 225 && size >= xmpPrefix.length + 2 && xmpPrefix.every((v, i) => bytes[p + 2 + i] === v)) {
      if (xmp) failure();
      try {
        xmp = new TextDecoder("utf-8", { fatal: true }).decode(
          bytes.subarray(p + 2 + xmpPrefix.length, p + size)
        );
      } catch {
        failure();
      }
    }
    p += size;
  }
  return failure();
}
function addIcc(jpeg, icc) {
  if (!icc.length || icc.length > 8 * 1024 * 1024)
    throw new HeifError("METADATA_PRESERVATION_FAILED", "metadata", "ICC profile exceeds supported size");
  const maximum = 65519;
  const count2 = Math.ceil(icc.length / maximum);
  const output = new Uint8Array(jpeg.length + icc.length + count2 * 18);
  output.set(jpeg.subarray(0, 2));
  let offset = 2;
  for (let i = 0; i < count2; i++) {
    const chunk = icc.subarray(i * maximum, (i + 1) * maximum);
    const length = chunk.length + 16;
    output.set([255, 226, length >> 8, length & 255], offset);
    output.set(iccPrefix, offset + 4);
    output.set([i + 1, count2], offset + 16);
    output.set(chunk, offset + 18);
    offset += chunk.length + 18;
  }
  output.set(jpeg.subarray(2), offset);
  return output;
}
function addXmp(jpeg, xml) {
  const bytes = new TextEncoder().encode(xml);
  const length = bytes.length + xmpPrefix.length + 2;
  if (length > 65535)
    throw new HeifError("METADATA_PRESERVATION_FAILED", "metadata", "XMP exceeds JPEG APP1 capacity");
  const output = new Uint8Array(jpeg.length + length + 2);
  output.set(jpeg.subarray(0, 2));
  output.set([255, 225, length >> 8, length & 255], 2);
  output.set(xmpPrefix, 6);
  output.set(bytes, 6 + xmpPrefix.length);
  output.set(jpeg.subarray(2), length + 4);
  return output;
}
function addExif(jpeg, tiff) {
  if (tiff.length + 6 > 65533)
    throw new HeifError("METADATA_PRESERVATION_FAILED", "metadata", "Exif exceeds JPEG APP1 capacity");
  const output = new Uint8Array(jpeg.length + tiff.length + 10);
  output.set(jpeg.subarray(0, 2));
  const length = tiff.length + 8;
  output.set([255, 225, length >> 8, length & 255, 69, 120, 105, 102, 0, 0], 2);
  output.set(tiff, 12);
  output.set(jpeg.subarray(2), 12 + tiff.length);
  return output;
}

// packages/jpeg/src/index.ts
function exportJpeg(image, metadata, engine, options = {}) {
  const quality = requireInteger(options.quality ?? 90, "quality", 1, 100);
  requireInteger(image.width, "width", 1, 65535);
  requireInteger(image.height, "height", 1, 65535);
  if (image.rgb.length !== image.width * image.height * 3 || image.report.outputSpace !== "srgb")
    throw new HeifError("INVALID_INPUT", "encode", "JPEG requires tightly packed sRGB8 RGB pixels");
  const sampling = options.subsampling ?? "420";
  if (!["420", "444"].includes(sampling))
    throw new HeifError("INVALID_INPUT", "encode", "Invalid JPEG subsampling");
  let bytes = addExif(
    engine.encodeJpeg(image.rgb, image.width, image.height, quality, sampling, options.progressive ?? false),
    metadata.tiff
  );
  if (metadata.xmp) bytes = addXmp(bytes, metadata.xmp);
  const profile = engine.getSrgbProfile();
  bytes = addIcc(bytes, profile);
  const structure = readJpeg(bytes);
  if (structure.width !== image.width || structure.height !== image.height || !structure.exif)
    throw new HeifError("ENCODE_FAILED", "encode", "Encoded JPEG dimensions or Exif are missing");
  const reread = parseTiff(structure.exif);
  if (!structure.icc || structure.icc.length !== profile.length || !profile.every((v, i) => structure.icc?.[i] === v))
    throw new HeifError(
      "METADATA_PRESERVATION_FAILED",
      "metadata",
      "Written sRGB ICC profile failed verification"
    );
  const xmpGps = structure.xmp ? parseXmp(structure.xmp).gpsStatus : "absent";
  if (metadata.report.gps === "preserved" && reread.gpsStatus !== "present" && xmpGps !== "present")
    throw new HeifError("METADATA_PRESERVATION_FAILED", "metadata", "Written GPS failed verification");
  return bytes;
}

// packages/core/src/dynamic-range.ts
function validateDeclaration(value) {
  if (value !== void 0 && !["auto", "hdr", "log"].includes(value))
    throw new HeifError("INVALID_INPUT", "inspect", "Unknown source dynamic range declaration");
}
function sourceKind(color, hasGainMap, declared) {
  const transfer = color.cicp?.transfer;
  if (declared === "log" || transfer === 9 || transfer === 10) return "log";
  if (transfer === 16) return "pq";
  if (transfer === 18) return "hlg";
  if (hasGainMap) return "gain-map";
  return declared === "hdr" ? "unknown" : "sdr";
}
function assertProcessable(state, color, declared) {
  validateDeclaration(declared);
  if (sourceKind(state.selected.color, state.selected.gainMapIds.length > 0, state.declaredDynamicRange) === "log" || declared === "log" || color?.source?.kind === "log" || color?.source?.kind === "cicp" && [9, 10].includes(color.source.transfer))
    throw new HeifError(
      "LOG_UNSUPPORTED",
      "color",
      "Log images are not supported in this release; provide a validated SDR export from the camera workflow",
      { details: { itemId: state.selected.item.id } }
    );
  if ((state.declaredDynamicRange === "hdr" || declared === "hdr") && !state.selected.color.icc && !state.selected.color.cicp && (!color?.source || color.source.kind === "auto"))
    throw new HeifError(
      "COLOR_PROFILE_REQUIRED",
      "color",
      "Declared HDR input requires an explicit supported ICC or PQ/HLG CICP encoding"
    );
}
function processingWarnings(state, report, declared) {
  const warnings = [...state.metadata.warnings];
  const kind = sourceKind(
    state.selected.color,
    state.selected.gainMapIds.length > 0,
    state.declaredDynamicRange
  );
  const stage = report ? "color" : "inspect";
  if (kind === "log" || declared === "log")
    warnings.push({
      code: "LOG_UNSUPPORTED",
      stage,
      message: "Log input identified; pixel processing is unsupported",
      itemId: state.selected.item.id
    });
  else if (["pq", "hlg", "gain-map"].includes(kind) || state.declaredDynamicRange === "hdr" || declared === "hdr" || report && ["pq", "hlg", "gain-map"].includes(report.sourceKind))
    warnings.push({
      code: "HDR_INPUT",
      stage,
      message: "\u8F93\u5165\u4E3A HDR \u56FE\u50CF\uFF1B\u8F93\u51FA\u4E3A SDR\uFF0C\u53EF\u80FD\u65E0\u6CD5\u6B63\u786E\u8FD8\u539F\u539F\u59CB HDR \u5916\u89C2\u3002",
      itemId: state.selected.item.id
    });
  if (report?.assumptions.includes("Unspecified source assumed sRGB"))
    warnings.push({
      code: "COLOR_ASSUMED_SRGB",
      stage,
      message: "Source color profile is missing; sRGB was assumed",
      itemId: state.selected.item.id
    });
  return warnings;
}

// packages/core/src/operations.ts
async function inspectSource(input, limits, selectedId, declaredDynamicRange) {
  validateDeclaration(declaredDynamicRange);
  const bytes = await snapshotInput(input, limits.maxInputBytes);
  const hash = await crypto.subtle.digest("SHA-256", new Uint8Array(bytes));
  const fileId = [...new Uint8Array(hash)].map((v) => v.toString(16).padStart(2, "0")).join("");
  const graph = parseHeif(bytes);
  let id = graph.primaryId;
  if (selectedId !== void 0) {
    const prefix = `${fileId}:item:`;
    if (!selectedId.startsWith(prefix) || !/^\d+$/.test(selectedId.slice(prefix.length)))
      throw new HeifError("INVALID_INPUT", "inspect", "Image ID belongs to a different input");
    id = Number(selectedId.slice(prefix.length));
  }
  const selected = selectImage(graph, id);
  if (selected.width * selected.height > limits.maxImagePixels)
    throw new HeifError("IMAGE_TOO_LARGE", "inspect", "Image exceeds the configured pixel limit");
  const metadata = readMetadata(graph, id);
  const info = makeImageInfo(fileId, graph, selected, metadata, declaredDynamicRange);
  return {
    graph,
    selected,
    metadata,
    info,
    fileId,
    ...declaredDynamicRange ? { declaredDynamicRange } : {}
  };
}
function makeImageInfo(fileId, graph, selected, metadata, declaredDynamicRange) {
  const id = `${fileId}:item:${selected.item.id}`;
  const kind = sourceKind(selected.color, selected.gainMapIds.length > 0, declaredDynamicRange);
  return {
    id,
    isPrimary: selected.item.id === graph.primaryId,
    codedWidth: selected.width,
    codedHeight: selected.height,
    displayWidth: selected.displayWidth,
    displayHeight: selected.displayHeight,
    gps: metadata.gpsStatus,
    representations: [
      {
        id: `${id}:source`,
        kind,
        bitDepth: selected.bitDepth,
        support: kind === "log" ? "unsupported" : kind === "unknown" ? "unverified" : "supported",
        reasons: kind === "log" ? ["Log pixel processing is unsupported"] : kind === "unknown" ? ["Declared HDR encoding requires explicit color evidence"] : kind === "gain-map" ? ["SDR author base supported; HDR reconstruction is unverified"] : []
      },
      ...selected.hdrRepresentationIds.map((item) => ({
        id: `${fileId}:item:${item}:hdr`,
        kind: "gain-map",
        bitDepth: selectImage(graph, item).bitDepth,
        support: "unverified",
        reasons: ["Gain-map parameters need an independently verified adapter"]
      }))
    ]
  };
}
function inspectResult(state, metadataDetails = false) {
  const hidden = new Set(
    state.graph.references.filter((r) => ["dimg", "thmb", "auxl"].includes(r.type)).flatMap((r) => r.type === "dimg" || r.type === "thmb" ? r.to : [r.from])
  );
  const images = [state.info];
  for (const item of state.graph.items.values())
    if (item.id !== state.selected.item.id && !hidden.has(item.id) && ["hvc1", "grid"].includes(item.type)) {
      const selected = selectImage(state.graph, item.id);
      images.push(makeImageInfo(state.fileId, state.graph, selected, readMetadata(state.graph, item.id)));
    }
  return {
    fileId: state.fileId,
    brands: state.graph.brands,
    images,
    warnings: processingWarnings(state),
    ...metadataDetails ? {
      metadata: {
        ifd0: [...state.metadata.ifd0.values()],
        exif: [...state.metadata.exif.values()],
        gps: [...state.metadata.gps.values()],
        ...state.metadata.xmp ? { xmp: state.metadata.xmp.fields } : {}
      }
    } : {}
  };
}
function estimatePeak(state, outputPixels = state.selected.width * state.selected.height) {
  const pixels = state.selected.width * state.selected.height;
  const bytesPerPixel = state.selected.bitDepth && state.selected.bitDepth > 8 ? 8 : 4;
  return Math.ceil(
    64 * 1024 * 1024 + state.graph.bytes.length * 3 + pixels * bytesPerPixel * (bytesPerPixel === 8 ? 3 : 2) + outputPixels * 9
  );
}
function snapshotRegion(frame2, region) {
  const p = frame2.plane;
  const r = region ?? { x: 0, y: 0, width: p.width, height: p.height };
  requireInteger(r.x, "region.x", 0, p.width - 1);
  requireInteger(r.y, "region.y", 0, p.height - 1);
  requireInteger(r.width, "region.width", 1, p.width - r.x);
  requireInteger(r.height, "region.height", 1, p.height - r.y);
  const stride = r.width * p.channels * (p.storageBits / 8);
  const bytes = new Uint8Array(stride * r.height);
  for (let y = 0; y < r.height; y++) {
    const start = (r.y + y) * p.rowStrideBytes + r.x * p.channels * (p.storageBits / 8);
    bytes.set(p.bytes.subarray(start, start + stride), y * stride);
  }
  return { ...frame2, plane: { ...p, width: r.width, height: r.height, rowStrideBytes: stride, bytes } };
}

// packages/core/src/protocol.ts
var protocolVersion = 1;
var buildId = "portable-libheif-f223c23-de265-1.1.3-emsdk-4.0.15-bridge3";

// packages/core/src/worker-entry.ts
var scope = globalThis;
var codec;
var source;
var frame;
var busy = false;
var admission;
scope.onmessage = (event) => {
  if (event.data?.type === "admission") {
    admission?.(event.data.approved === true);
    admission = void 0;
    return;
  }
  const request = event.data;
  if (request.version !== protocolVersion || busy) return;
  busy = true;
  const timingsMs = {};
  const started = performance.now();
  let stageStarted = started;
  let currentStage = "init";
  const mark = (stage) => {
    const now = performance.now();
    timingsMs[currentStage] = (timingsMs[currentStage] ?? 0) + now - stageStarted;
    currentStage = stage;
    stageStarted = now;
  };
  const send = (response, transfer) => scope.postMessage(response, transfer);
  const progress = (stage) => {
    mark(stage);
    send({ version: 1, jobId: request.jobId, type: "progress", event: { jobId: request.jobId, stage } });
  };
  const admit = async (bytes) => {
    const approved = await new Promise((resolve) => {
      admission = resolve;
      send({ version: 1, jobId: request.jobId, type: "admission", bytes });
    });
    if (!approved) throw new HeifError("MEMORY_BUDGET_EXCEEDED", "queue", "Worker memory admission rejected");
  };
  const initialize = async () => {
    if (!codec) {
      let wasm;
      if (request.manifest) {
        const response = await fetch(request.wasmUrl ?? "");
        if (!response.ok)
          throw new HeifError("ASSET_LOAD_FAILED", "init", "Unable to fetch the verified WASM asset");
        const reader = response.body?.getReader();
        if (!reader) throw new HeifError("ASSET_LOAD_FAILED", "init", "WASM response is empty");
        const chunks = [];
        let size = 0;
        try {
          while (true) {
            const { value, done } = await reader.read();
            if (done) break;
            size += value.length;
            if (size > request.manifest.wasmBytes)
              throw new HeifError("WASM_INIT_FAILED", "init", "WASM size differs from manifest");
            chunks.push(value);
          }
        } finally {
          await reader.cancel();
          reader.releaseLock();
        }
        wasm = new Uint8Array(size);
        let offset = 0;
        for (const chunk of chunks) {
          wasm.set(chunk, offset);
          offset += chunk.length;
        }
        const digest = await crypto.subtle.digest("SHA-256", new Uint8Array(wasm));
        const hash = [...new Uint8Array(digest)].map((value) => value.toString(16).padStart(2, "0")).join("");
        if (hash !== request.manifest.sha256 || size !== request.manifest.wasmBytes)
          throw new HeifError("WASM_INIT_FAILED", "init", "WASM checksum differs from manifest");
      }
      codec = await createNativeCodec(request.wasmUrl, wasm);
    }
    return codec;
  };
  const run = async () => {
    if (request.operation === "capabilities") {
      await initialize();
      return {
        value: {
          codec: { support: "supported", reasons: ["HEVC portable WASM verified on device fixtures"] },
          bitDepths: [8, 10, 12],
          simd: { support: "unsupported", reasons: ["Portable build"] },
          threads: { support: "unsupported", reasons: ["Exclusive single-threaded Worker"] },
          hdrPreview: { support: "unverified", reasons: ["HDR display/headroom has not been verified"] },
          buildId
        }
      };
    }
    if (request.input) {
      progress("inspect");
      source = await inspectSource(
        request.input,
        request.limits,
        request.options?.imageId,
        request.options?.sourceDynamicRange
      );
      if (request.operation === "inspect")
        return { value: inspectResult(source, request.options?.metadataDetails) };
      assertProcessable(source, request.options?.color);
      await admit(estimatePeak(source, 0));
      if (request.options?.representationId && request.options.representationId !== source.info.representations[0]?.id)
        throw new HeifError("GAIN_MAP_UNSUPPORTED", "decode", "Requested HDR representation is unverified");
      const native = await initialize();
      progress("decode");
      frame = native.decode(
        source.graph.bytes,
        source.selected,
        request.limits.maxImagePixels,
        Math.min(request.limits.memoryBudgetBytes, 1024 * 1024 * 1024)
      );
    }
    if (!source || !frame)
      throw new HeifError("RESOURCE_DISPOSED", "decode", "Decoded session is unavailable");
    assertProcessable(source, request.options?.color, request.options?.sourceDynamicRange);
    if (request.options?.imageId && request.options.imageId !== source.info.id)
      throw new HeifError("INVALID_INPUT", "inspect", "Image selection differs from decoded handle");
    if (request.operation === "open")
      return { value: { image: source.info, representation: source.info.representations[0] } };
    if (request.operation === "pixels") {
      const snapshot = snapshotRegion(frame, request.options?.region);
      return { value: snapshot, transfer: [snapshot.plane.bytes.buffer] };
    }
    if (request.operation === "preview" && request.options?.dynamicRange === "required-hdr")
      throw new HeifError(
        "HDR_RENDER_UNAVAILABLE",
        "render",
        "HDR display output is not validated on this environment"
      );
    progress("color");
    const options = request.options ?? {};
    if (options.dynamicRange !== void 0 && !["sdr", "auto", "required-hdr"].includes(options.dynamicRange))
      throw new HeifError("INVALID_INPUT", "render", "Unknown preview dynamic range");
    const resize = request.operation === "preview" ? { maxWidth: options.maxWidth ?? 1920, maxHeight: options.maxHeight ?? 1920 } : options.resize;
    if (resize) {
      requireInteger(resize.maxWidth, "maxWidth", 1, 65535);
      requireInteger(resize.maxHeight, "maxHeight", 1, 65535);
    }
    const scale = resize ? Math.min(
      resize.maxWidth / frame.plane.width,
      resize.maxHeight / frame.plane.height,
      resize.allowUpscale ? Infinity : 1
    ) : 1;
    const outputPixels = Math.max(1, Math.round(frame.plane.width * scale)) * Math.max(1, Math.round(frame.plane.height * scale));
    let gain;
    if (options.color?.sdrStrategy === "remap" && source.selected.gainMapIds.length) {
      const tmap = source.selected.hdrRepresentationIds[0];
      const gainId = source.selected.gainMapIds[0];
      if (!tmap || !gainId)
        throw new HeifError("GAIN_MAP_UNSUPPORTED", "color", "A standard ISO tmap is required for remapping");
      const metadata2 = parseIsoGainMetadata(readItem(source.graph, tmap, 4096));
      const selection = selectImage(source.graph, gainId);
      await admit(estimatePeak(source, outputPixels) + selection.width * selection.height * 8);
      const gainFrame = (await initialize()).decode(
        source.graph.bytes,
        selection,
        request.limits.maxImagePixels,
        Math.min(request.limits.memoryBudgetBytes, 1024 * 1024 * 1024)
      );
      gain = { frame: gainFrame, metadata: metadata2 };
    } else await admit(estimatePeak(source, outputPixels));
    const image = processColor(
      frame,
      await initialize(),
      { ...options, ...resize ? { resize } : {} },
      source.selected.gainMapIds.length > 0,
      gain
    );
    if (request.operation === "preview") {
      const rgba = new Uint8Array(image.width * image.height * 4);
      for (let i = 0; i < image.width * image.height; i++) {
        rgba[i * 4] = image.rgb[i * 3] ?? 0;
        rgba[i * 4 + 1] = image.rgb[i * 3 + 1] ?? 0;
        rgba[i * 4 + 2] = image.rgb[i * 3 + 2] ?? 0;
        rgba[i * 4 + 3] = 255;
      }
      const warnings2 = processingWarnings(source, image.report, options.sourceDynamicRange);
      if (options.dynamicRange === "auto")
        warnings2.push({
          code: "HDR_FALLBACK",
          stage: "render",
          message: "SDR preview used because HDR output is unverified"
        });
      return {
        value: { width: image.width, height: image.height, rgba, colorReport: image.report, warnings: warnings2 },
        transfer: [rgba.buffer]
      };
    }
    progress("metadata");
    const metadata = prepareMetadata(source.metadata, image.width, image.height, options.metadata);
    progress("encode");
    const bytes = exportJpeg(image, metadata, await initialize(), options);
    mark("complete");
    timingsMs.total = performance.now() - started;
    const warnings = processingWarnings(source, image.report, options.sourceDynamicRange);
    for (const field of metadata.report.fields)
      if (["invalid", "not-representable"].includes(field.status))
        warnings.push({
          code: "METADATA_FIELD_OMITTED",
          stage: "metadata",
          field: field.tag,
          message: field.reason ?? "Metadata field could not be preserved"
        });
    if (metadata.report.gps === "invalid")
      warnings.push({
        code: "GPS_INVALID",
        stage: "metadata",
        message: "GPS could not be preserved and was omitted; see the metadata field report"
      });
    return {
      value: {
        blob: new Blob([new Uint8Array(bytes)], { type: "image/jpeg" }),
        mimeType: "image/jpeg",
        width: image.width,
        height: image.height,
        colorReport: image.report,
        metadataReport: { ...metadata.report, iccBytes: readJpeg(bytes).icc?.length ?? 0 },
        warnings,
        timingsMs
      }
    };
  };
  run().then(
    (result) => send({ version: 1, jobId: request.jobId, type: "result", value: result.value }, result.transfer),
    (error) => send({ version: 1, jobId: request.jobId, type: "error", error: serializeError(error) })
  ).finally(() => {
    busy = false;
  });
};
/*! Bundled license information:

xmlchars/xml/1.0/ed5.js:
  (**
   * Character classes and associated utilities for the 5th edition of XML 1.0.
   *
   * @author Louis-Dominique Dubeau
   * @license MIT
   * @copyright Louis-Dominique Dubeau
   *)

xmlchars/xml/1.1/ed2.js:
  (**
   * Character classes and associated utilities for the 2nd edition of XML 1.1.
   *
   * @author Louis-Dominique Dubeau
   * @license MIT
   * @copyright Louis-Dominique Dubeau
   *)

xmlchars/xmlns/1.0/ed3.js:
  (**
   * Character class utilities for XML NS 1.0 edition 3.
   *
   * @author Louis-Dominique Dubeau
   * @license MIT
   * @copyright Louis-Dominique Dubeau
   *)
*/
//# sourceMappingURL=worker.js.map