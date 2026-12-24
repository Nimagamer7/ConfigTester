#!/usr/bin/env python3
"""Config Tester - Windows Desktop Edition.

Real multi-protocol proxy config & subscription scanner supporting:
- URI configs: VLESS, VMess, Trojan, Shadowsocks, SSR, Hysteria2/hy2, TUIC, WireGuard/wg, Host:Port
- JSON configs: Xray/V2Ray objects & arrays, Sing-box outbounds, raw VMess JSON, generic host:port JSON
- Subscription URLs (plain, Base64, or JSON) with quota/expiry metadata
- Test Modes: Both (Real + TCP), Real (DNS + TCP + TLS/SNI + HTTP), TCP (fast TCPing)
- Real HTTPS GeoIP lookup (ipwho.is -> freeipapi.com -> ipinfo.io) with caching & Persian names
"""

from __future__ import annotations

import base64
import concurrent.futures
import csv
import json
import os
import re
import socket
import ssl
import sys
import threading
import time
import urllib.parse
import urllib.request
from dataclasses import dataclass
from enum import Enum
from typing import Dict, List, Optional, Tuple

from PyQt6.QtCore import QObject, Qt, QThread, pyqtSignal
from PyQt6.QtGui import QColor, QFont, QIcon
from PyQt6.QtWidgets import (
    QApplication,
    QButtonGroup,
    QComboBox,
    QDialog,
    QFileDialog,
    QFrame,
    QHBoxLayout,
    QHeaderView,
    QLabel,
    QMainWindow,
    QMessageBox,
    QPlainTextEdit,
    QProgressBar,
    QPushButton,
    QRadioButton,
    QSpinBox,
    QTableWidget,
    QTableWidgetItem,
    QVBoxLayout,
    QWidget,
)

# ---------------------------------------------------------------------------
# Country localization & formatting
# ---------------------------------------------------------------------------

PERSIAN_COUNTRIES: Dict[str, str] = {
    "IR": "ایران", "DE": "آلمان", "NL": "هلند", "US": "آمریکا", "GB": "انگلستان",
    "UK": "انگلستان", "FR": "فرانسه", "FI": "فنلاند", "SE": "سوئد", "TR": "ترکیه",
    "CA": "کانادا", "SG": "سنگاپور", "JP": "ژاپن", "CH": "سوئیس", "AT": "اتریش",
    "PL": "لهستان", "RU": "روسیه", "AE": "امارات", "IT": "ایتالیا", "ES": "اسپانیا",
    "AU": "استرالیا", "BR": "برزیل", "IN": "هند", "HK": "هنگ‌کنگ", "NO": "نروژ",
    "DK": "دانمارک", "BE": "بلژیک", "RO": "رومانی", "CZ": "چک", "IE": "ایرلند",
    "KR": "کره جنوبی", "TW": "تایوان", "UA": "اوکراین", "BG": "بلغارستان",
    "HU": "مجارستان", "LU": "لوکزامبورگ", "PT": "پرتغال", "GR": "یونان",
    "AM": "ارمنستان", "GE": "گرجستان", "AZ": "آذربایجان", "BH": "بحرین",
    "QA": "قطر", "OM": "عمان", "KW": "کویت", "SA": "عربستان", "IQ": "عراق",
    "LV": "لتونی", "LT": "لیتوانی", "EE": "استونی", "SK": "اسلواکی",
    "SI": "اسلوونی", "HR": "کرواسی", "RS": "صربستان", "MD": "مولداوی",
    "IS": "ایسلند", "CY": "قبرس", "MT": "مالت", "AL": "آلبانی", "MX": "مکزیک",
    "AR": "آرژانتین", "CL": "شیلی", "CO": "کلمبیا", "ZA": "آفریقای جنوبی",
    "EG": "مصر", "MY": "مالزی", "TH": "تایلند", "VN": "ویتنام", "ID": "اندونزی",
    "PH": "فیلیپین", "CN": "چین", "KZ": "قزاقستان", "UZ": "ازبکستان", "NZ": "نیوزیلند",
}


def country_to_persian(code: Optional[str], fallback: Optional[str] = None) -> str:
    if code:
        c = code.strip().upper()
        if c in PERSIAN_COUNTRIES:
            return PERSIAN_COUNTRIES[c]
    return fallback.strip() if fallback and fallback.strip() else "نامشخص"


def country_to_flag(code: Optional[str]) -> str:
    if not code:
        return "🌐"
    c = code.strip().upper()
    if len(c) != 2 or not c.isalpha():
        return "🌐"
    return chr(ord(c[0]) - 0x41 + 0x1F1E6) + chr(ord(c[1]) - 0x41 + 0x1F1E6)


def format_bytes(num_bytes: int) -> str:
    if num_bytes <= 0:
        return "0 B"
    units = ("B", "KB", "MB", "GB", "TB")
    val = float(num_bytes)
    idx = 0
    while val >= 1024 and idx < len(units) - 1:
        val /= 1024.0
        idx += 1
    return f"{int(val)} {units[idx]}" if idx == 0 else f"{val:.2f} {units[idx]}"


def format_remaining(expire_epoch: int) -> str:
    if expire_epoch <= 0:
        return "نامحدود"
    diff = expire_epoch - int(time.time())
    if diff <= 0:
        return "منقضی شده"
    days = diff // 86400
    hours = (diff % 86400) // 3600
    if days > 0:
        return f"{days} روز باقی‌مانده"
    if hours > 0:
        return f"{hours} ساعت باقی‌مانده"
    return "کمتر از یک ساعت"


# ---------------------------------------------------------------------------
# Data models & Config Parser (URIs + JSON + Subscriptions)
# ---------------------------------------------------------------------------

class TestMode(Enum):
    BOTH = "هر دو (واقعی + TCP)"
    REAL = "تست واقعی"
    TCP = "تست TCP"


UDP_PROTOCOLS = {"HYSTERIA2", "TUIC", "WIREGUARD"}
IGNORED_OUTBOUNDS = {
    "freedom", "blackhole", "dns", "direct", "block",
    "loopback", "selector", "urltest", "fallback",
}
SUPPORTED_SCHEMES = (
    "vless://", "vmess://", "trojan://", "ss://", "ssr://",
    "hysteria2://", "hy2://", "tuic://", "wireguard://", "wg://",
)
HOST_PORT_RE = re.compile(r"^(\[[0-9a-fA-F:]+]|[a-zA-Z0-9.-]+):(\d{1,5})$")
IP_LITERAL_RE = re.compile(r"^(\d{1,3}\.){3}\d{1,3}$|^[0-9a-fA-F:]+$")
HTTP_STATUS_RE = re.compile(r"HTTP/\d\.\d\s+(\d{3})")


@dataclass
class ParsedConfig:
    raw_uri: str
    protocol: str
    remark: str
    host: str
    port: int
    security: str
    sni: Optional[str]
    transport: str


@dataclass
class GeoInfo:
    ip: str
    country_code: str
    country_persian: str
    flag_emoji: str
    city: str
    region: str
    isp: str
    asn: str
    timezone: str
    lat: Optional[float]
    lon: Optional[float]


@dataclass
class TestResult:
    config: ParsedConfig
    status: str  # ONLINE, UDP_CHECK, FAILED
    resolved_ip: Optional[str] = None
    dns_ms: Optional[int] = None
    min_ping_ms: Optional[int] = None
    avg_ping_ms: Optional[int] = None
    jitter_ms: Optional[int] = None
    success_probes: int = 0
    total_probes: int = 0
    tls_ms: Optional[int] = None
    tls_verified: Optional[bool] = None
    real_ping_ms: Optional[int] = None
    http_status: Optional[int] = None
    geo: Optional[GeoInfo] = None
    error: Optional[str] = None


def try_decode_base64(text: str) -> Optional[str]:
    sanitized = re.sub(r"[\s\r\n]+", "", text.strip())
    if not sanitized:
        return None
    rem = len(sanitized) % 4
    if rem == 2:
        sanitized += "=="
    elif rem == 3:
        sanitized += "="
    for decoder in (base64.urlsafe_b64decode, base64.b64decode):
        try:
            decoded = decoder(sanitized.encode("ascii")).decode("utf-8")
            if decoded and "\x00" not in decoded:
                return decoded
        except Exception:
            continue
    return None


def looks_like_json(text: str) -> bool:
    t = text.strip()
    return (t.startswith("{") and t.endswith("}")) or (t.startswith("[") and t.endswith("]"))


def is_subscription_url(text: str) -> bool:
    t = text.strip()
    return (
        "\n" not in t
        and " " not in t
        and len(t) > 10
        and t.lower().startswith(("http://", "https://"))
    )


def split_host_port(raw: str) -> Optional[Tuple[str, int]]:
    cleaned = raw.strip()
    if not cleaned:
        return None
    if cleaned.startswith("["):
        end = cleaned.find("]")
        if end == -1:
            return None
        host = cleaned[1:end]
        port_part = cleaned[end + 1:].lstrip(":").split(",", 1)[0]
    else:
        idx = cleaned.rfind(":")
        if idx == -1:
            return None
        host = cleaned[:idx].strip()
        port_part = cleaned[idx + 1:].strip().split(",", 1)[0]
    try:
        port = int(port_part)
        if host and 1 <= port <= 65535:
            return host, port
    except ValueError:
        return None
    return None


def map_protocol(raw: str, default: str = "VLESS") -> str:
    r = raw.strip().lower()
    mapping = {
        "vless": "VLESS",
        "vmess": "VMESS",
        "trojan": "TROJAN",
        "shadowsocks": "SHADOWSOCKS",
        "ss": "SHADOWSOCKS",
        "shadowsocksr": "SSR",
        "ssr": "SSR",
        "hysteria2": "HYSTERIA2",
        "hy2": "HYSTERIA2",
        "hysteria": "HYSTERIA2",
        "tuic": "TUIC",
        "wireguard": "WIREGUARD",
        "wg": "WIREGUARD",
        "socks": "SOCKS",
        "socks5": "SOCKS",
        "socks4": "SOCKS",
        "http": "HTTP",
        "https": "HTTP",
    }
    return mapping.get(r, default)


def get_header_ci(obj: dict, key: str) -> Optional[str]:
    if not isinstance(obj, dict):
        return None
    for k, v in obj.items():
        if str(k).lower() == key.lower():
            val = str(v).strip()
            if val:
                return val
    return None


def parse_singbox_outbound(ob: dict, top_remark: str, raw_json: str) -> Optional[ParsedConfig]:
    raw_type = str(ob.get("type", "")).strip().lower()
    if not raw_type or raw_type in IGNORED_OUTBOUNDS:
        return None
    host = str(ob.get("server", "")).strip()
    try:
        port = int(ob.get("server_port", 0))
    except (TypeError, ValueError):
        return None
    if not host or not (1 <= port <= 65535):
        return None

    protocol = map_protocol(raw_type, "VLESS")
    tls_obj = ob.get("tls") if isinstance(ob.get("tls"), dict) else {}
    reality_obj = tls_obj.get("reality") if isinstance(tls_obj.get("reality"), dict) else {}
    if reality_obj.get("enabled"):
        security = "reality"
    elif tls_obj.get("enabled") or protocol in ("HYSTERIA2", "TUIC"):
        security = "tls"
    elif protocol == "WIREGUARD":
        security = "noise"
    else:
        security = "none"

    tr_obj = ob.get("transport") if isinstance(ob.get("transport"), dict) else {}
    if protocol in ("HYSTERIA2", "TUIC"):
        transport = "udp"
    elif protocol == "WIREGUARD":
        transport = "wg"
    else:
        transport = str(tr_obj.get("type", "tcp")).strip().lower() or "tcp"

    sni = (
        str(tls_obj.get("server_name", "")).strip()
        or get_header_ci(tr_obj.get("headers") or {}, "host")
        or str(tr_obj.get("host", "")).strip()
        or None
    )

    tag = str(ob.get("tag", "")).strip()
    if tag.lower() == "proxy":
        tag = ""
    remark = tag or top_remark or f"{protocol} JSON - {host}:{port}"
    return ParsedConfig(raw_json, protocol, remark, host, port, security, sni, transport)


def parse_xray_outbound(
    ob: dict,
    top_remark: str,
    raw_container: str,
    idx: int,
    total: int,
) -> Optional[ParsedConfig]:
    raw_type = str(ob.get("protocol") or ob.get("type") or "").strip().lower()
    if not raw_type or raw_type in IGNORED_OUTBOUNDS:
        return None

    if "server" in ob and "server_port" in ob:
        raw = raw_container if total == 1 else json.dumps(ob, ensure_ascii=False)
        return parse_singbox_outbound(ob, top_remark, raw)

    settings = ob.get("settings")
    if not isinstance(settings, dict):
        return None
    stream = ob.get("streamSettings") if isinstance(ob.get("streamSettings"), dict) else {}
    protocol = map_protocol(raw_type, "VLESS")

    host = ""
    port = 0
    vnext = settings.get("vnext")
    servers = settings.get("servers")
    peers = settings.get("peers")
    if isinstance(vnext, list) and vnext and isinstance(vnext[0], dict):
        host = str(vnext[0].get("address", "")).strip()
        try:
            port = int(vnext[0].get("port", 0))
        except (TypeError, ValueError):
            port = 0
    elif isinstance(servers, list) and servers and isinstance(servers[0], dict):
        host = str(servers[0].get("address", "")).strip()
        try:
            port = int(servers[0].get("port", 0))
        except (TypeError, ValueError):
            port = 0
    elif isinstance(peers, list) and peers and isinstance(peers[0], dict):
        hp = split_host_port(str(peers[0].get("endpoint", "")))
        if hp:
            host, port = hp
    else:
        host = str(settings.get("address") or settings.get("server") or "").strip()
        try:
            port = int(settings.get("port") or settings.get("server_port") or 0)
        except (TypeError, ValueError):
            port = 0

    if not host or not (1 <= port <= 65535):
        return None

    if protocol in ("HYSTERIA2", "TUIC"):
        transport = "udp"
    elif protocol == "WIREGUARD":
        transport = "wg"
    else:
        transport = str(stream.get("network", "tcp")).strip().lower() or "tcp"

    raw_sec = str(stream.get("security", "")).strip().lower()
    if raw_sec:
        security = raw_sec
    elif protocol in ("HYSTERIA2", "TUIC"):
        security = "tls"
    elif protocol == "WIREGUARD":
        security = "noise"
    else:
        security = "none"

    tls_s = stream.get("tlsSettings") if isinstance(stream.get("tlsSettings"), dict) else {}
    real_s = stream.get("realitySettings") if isinstance(stream.get("realitySettings"), dict) else {}
    ws_s = stream.get("wsSettings") if isinstance(stream.get("wsSettings"), dict) else {}
    hu_s = stream.get("httpupgradeSettings") if isinstance(stream.get("httpupgradeSettings"), dict) else {}
    xh_s = (
        stream.get("xhttpSettings")
        if isinstance(stream.get("xhttpSettings"), dict)
        else stream.get("splithttpSettings") if isinstance(stream.get("splithttpSettings"), dict) else {}
    )
    sni = (
        str(tls_s.get("serverName", "")).strip()
        or str(real_s.get("serverName", "")).strip()
        or str(ws_s.get("host", "")).strip()
        or get_header_ci(ws_s.get("headers") or {}, "host")
        or str(hu_s.get("host", "")).strip()
        or str(xh_s.get("host", "")).strip()
        or None
    )

    tag = str(ob.get("tag", "")).strip()
    if tag.lower() == "proxy":
        tag = ""
    if top_remark and total == 1:
        remark = top_remark
    elif top_remark and tag:
        remark = f"{top_remark} · {tag}"
    elif tag:
        remark = tag
    elif top_remark:
        remark = f"{top_remark} #{idx + 1}"
    else:
        remark = f"{protocol} JSON - {host}:{port}"

    stored_raw = raw_container if total == 1 else json.dumps(ob, ensure_ascii=False)
    return ParsedConfig(stored_raw, protocol, remark, host, port, security, sni, transport)


def parse_json_object(root: dict, raw_text: str, fallback_idx: int) -> List[ParsedConfig]:
    top_remark = str(
        root.get("remarks") or root.get("remark") or root.get("ps") or root.get("tag") or ""
    ).strip()

    outbounds = root.get("outbounds")
    if isinstance(outbounds, list) and outbounds:
        found: List[ParsedConfig] = []
        for i, ob in enumerate(outbounds):
            if isinstance(ob, dict):
                item = parse_xray_outbound(ob, top_remark, raw_text, i, len(outbounds))
                if item:
                    found.append(item)
        if found:
            return found

    if "protocol" in root:
        item = parse_xray_outbound(root, top_remark, raw_text, 0, 1)
        if item:
            return [item]

    if "server" in root and "server_port" in root:
        item = parse_singbox_outbound(root, top_remark, raw_text)
        if item:
            return [item]

    if "add" in root and "port" in root:
        host = str(root.get("add", "")).strip()
        try:
            port = int(root.get("port", 0))
        except (TypeError, ValueError):
            port = 0
        if host and 1 <= port <= 65535:
            remark = str(root.get("ps", "")).strip() or f"VMess JSON #{fallback_idx} - {host}:{port}"
            sec = str(root.get("tls", "none")).strip().lower() or "none"
            sni = str(root.get("sni") or root.get("host") or "").strip() or None
            net = str(root.get("net", "tcp")).strip().lower() or "tcp"
            return [ParsedConfig(raw_text, "VMESS", remark, host, port, sec, sni, net)]

    g_host = str(root.get("host") or root.get("address") or root.get("ip") or "").strip()
    try:
        g_port = int(root.get("port", 0))
    except (TypeError, ValueError):
        g_port = 0
    if g_host and 1 <= g_port <= 65535:
        proto = map_protocol(str(root.get("type") or root.get("protocol") or ""), "ENDPOINT")
        sec = str(root.get("security") or root.get("tls") or ("tls" if g_port == 443 else "none")).strip().lower()
        sni = str(root.get("sni") or root.get("serverName") or root.get("server_name") or "").strip() or None
        net = str(root.get("network") or root.get("net") or "tcp").strip().lower() or "tcp"
        remark = top_remark or f"{proto} JSON - {g_host}:{g_port}"
        return [ParsedConfig(raw_text, proto, remark, g_host, g_port, sec, sni, net)]

    return []


def parse_json_input(text: str) -> List[ParsedConfig]:
    results: List[ParsedConfig] = []
    try:
        data = json.loads(text)
    except Exception:
        return results
    if isinstance(data, list):
        for i, item in enumerate(data, start=1):
            if isinstance(item, dict):
                results.extend(parse_json_object(item, json.dumps(item, ensure_ascii=False), i))
    elif isinstance(data, dict):
        results.extend(parse_json_object(data, text.strip(), 1))
    return results


def parse_uri_based(line: str, protocol: str) -> Optional[ParsedConfig]:
    normalized = re.sub(r"^hy2://", "hysteria2://", line, flags=re.I)
    normalized = re.sub(r"^wg://", "wireguard://", normalized, flags=re.I)
    frag = ""
    if "#" in normalized:
        without_frag, frag_raw = normalized.split("#", 1)
        frag = urllib.parse.unquote_plus(frag_raw)
    else:
        without_frag = normalized

    if "://" not in without_frag:
        return None
    after = without_frag.split("://", 1)[1]
    query_str = ""
    if "?" in after:
        auth_path, query_str = after.split("?", 1)
    else:
        auth_path = after
    authority = auth_path.split("/", 1)[0]
    host_port = authority.rsplit("@", 1)[-1]
    hp = split_host_port(host_port)
    if not hp:
        return None
    host, port = hp

    params = {k.lower(): v[0] for k, v in urllib.parse.parse_qs(query_str).items() if v}
    if protocol == "TROJAN":
        sec = params.get("security", "tls") or "tls"
    elif protocol in ("HYSTERIA2", "TUIC"):
        sec = "tls"
    elif protocol == "WIREGUARD":
        sec = "noise"
    else:
        sec = params.get("security", "none") or "none"

    sni = params.get("sni") or params.get("peer") or params.get("host") or None
    if protocol in ("HYSTERIA2", "TUIC"):
        tr = "udp"
    elif protocol == "WIREGUARD":
        tr = "wg"
    else:
        tr = (params.get("type") or params.get("net") or "tcp").lower()

    remark = frag.strip() or f"{protocol} - {host}:{port}"
    return ParsedConfig(line, protocol, remark, host, port, sec.lower(), sni, tr)


def parse_single_line(raw: str) -> Optional[ParsedConfig]:
    line = raw.strip()
    low = line.lower()
    if low.startswith("vless://"):
        return parse_uri_based(line, "VLESS")
    if low.startswith("trojan://"):
        return parse_uri_based(line, "TROJAN")
    if low.startswith(("hysteria2://", "hy2://")):
        return parse_uri_based(line, "HYSTERIA2")
    if low.startswith("tuic://"):
        return parse_uri_based(line, "TUIC")
    if low.startswith(("wireguard://", "wg://")):
        return parse_uri_based(line, "WIREGUARD")
    if low.startswith("vmess://"):
        payload = line[8:].split("#", 1)[0].strip()
        decoded = try_decode_base64(payload)
        if not decoded:
            return None
        try:
            obj = json.loads(decoded)
        except Exception:
            return None
        items = parse_json_object(obj, line, 1) if isinstance(obj, dict) else []
        return items[0] if items else None
    if low.startswith("ss://"):
        body = line[5:]
        frag = ""
        if "#" in body:
            body, frag_raw = body.split("#", 1)
            frag = urllib.parse.unquote_plus(frag_raw)
        before_q = body.split("?", 1)[0]
        if "@" in before_q:
            hp_raw = before_q.rsplit("@", 1)[-1].split("/", 1)[0]
        else:
            decoded = try_decode_base64(before_q)
            if not decoded:
                return None
            hp_raw = decoded.rsplit("@", 1)[-1].split("/", 1)[0]
        hp = split_host_port(hp_raw)
        if not hp:
            return None
        return ParsedConfig(line, "SHADOWSOCKS", frag.strip() or f"SS - {hp[0]}:{hp[1]}", hp[0], hp[1], "aead", None, "tcp")
    if low.startswith("ssr://"):
        decoded = try_decode_base64(line[6:].strip())
        if not decoded:
            return None
        main = decoded.split("/?", 1)[0]
        parts = main.split(":")
        if len(parts) < 6:
            return None
        try:
            port = int(parts[1])
        except ValueError:
            return None
        host = parts[0].strip()
        if not host or not (1 <= port <= 65535):
            return None
        remark = ""
        if "/?" in decoded:
            qs = urllib.parse.parse_qs(decoded.split("/?", 1)[1])
            if "remarks" in qs and qs["remarks"]:
                remark = try_decode_base64(qs["remarks"][0]) or ""
        return ParsedConfig(line, "SSR", remark.strip() or f"SSR - {host}:{port}", host, port, "obfs", None, "tcp")

    m = HOST_PORT_RE.match(line)
    if m:
        host = m.group(1).strip("[]")
        port = int(m.group(2))
        if 1 <= port <= 65535:
            return ParsedConfig(line, "ENDPOINT", f"{host}:{port}", host, port, "tls" if port == 443 else "none", host if port == 443 else None, "tcp")
    return None


def parse_batch(raw_input: str) -> List[ParsedConfig]:
    text = raw_input.strip()
    if not text:
        return []
    if not looks_like_json(text) and not any(s in text.lower() for s in SUPPORTED_SCHEMES):
        decoded = try_decode_base64(text)
        if decoded and (looks_like_json(decoded) or any(s in decoded.lower() for s in SUPPORTED_SCHEMES)):
            text = decoded.strip()

    if looks_like_json(text):
        json_items = parse_json_input(text)
        if json_items:
            seen = set()
            unique: List[ParsedConfig] = []
            for it in json_items:
                if it.raw_uri not in seen:
                    seen.add(it.raw_uri)
                    unique.append(it)
            return unique

    results: List[ParsedConfig] = []
    seen = set()
    for line in text.splitlines():
        s = line.strip()
        if not s or s.startswith("#"):
            continue
        if looks_like_json(s):
            for it in parse_json_input(s):
                if it.raw_uri not in seen:
                    seen.add(it.raw_uri)
                    results.append(it)
        else:
            it = parse_single_line(s)
            if it and it.raw_uri not in seen:
                seen.add(it.raw_uri)
                results.append(it)
    return results


# ---------------------------------------------------------------------------
# Subscription fetcher + GeoIP + Real network tester
# ---------------------------------------------------------------------------

def fetch_subscription(url: str) -> Tuple[str, List[ParsedConfig], str]:
    req = urllib.request.Request(
        url.strip(),
        headers={"User-Agent": "v2rayNG/1.8.5", "Accept": "*/*"},
    )
    with urllib.request.urlopen(req, timeout=15) as resp:
        body = resp.read().decode("utf-8", errors="replace")
        configs = parse_batch(body)
        if not configs:
            raise ValueError("هیچ کانفیگ معتبری در این لینک اشتراک پیدا نشد.")
        title_hdr = resp.headers.get("profile-title", "").strip()
        if title_hdr.lower().startswith("base64:"):
            title = (try_decode_base64(title_hdr[7:]) or "").strip()
        else:
            title = title_hdr
        if not title:
            title = urllib.parse.urlparse(url).hostname or "اشتراک"

        ui_hdr = resp.headers.get("subscription-userinfo", "")
        meta_parts: List[str] = []
        if ui_hdr:
            kv = {}
            for part in ui_hdr.split(";"):
                if "=" in part:
                    k, v = part.strip().split("=", 1)
                    try:
                        kv[k.lower().strip()] = int(v.strip())
                    except ValueError:
                        pass
            total = kv.get("total", 0)
            used = kv.get("upload", 0) + kv.get("download", 0)
            if total > 0:
                meta_parts.append(f"مصرف: {format_bytes(used)} / {format_bytes(total)}")
            if kv.get("expire", 0) > 0:
                meta_parts.append(format_remaining(kv["expire"]))
        meta = " | ".join(meta_parts)
        return title, configs, meta


class GeoIpClient:
    def __init__(self) -> None:
        self._cache: Dict[str, GeoInfo] = {}
        self._lock = threading.Lock()
        self._sem = threading.Semaphore(3)

    def lookup(self, ip: str) -> Optional[GeoInfo]:
        clean = ip.strip()
        if not clean or clean.startswith(("10.", "127.", "192.168.", "::1")):
            return None
        with self._lock:
            if clean in self._cache:
                return self._cache[clean]
        with self._sem:
            with self._lock:
                if clean in self._cache:
                    return self._cache[clean]
            info = (
                self._from_ipwhois(clean)
                or self._from_freeipapi(clean)
                or self._from_ipinfo(clean)
            )
            if info:
                with self._lock:
                    self._cache[clean] = info
            return info

    def _get_json(self, url: str) -> Optional[dict]:
        try:
            req = urllib.request.Request(url, headers={"User-Agent": "ConfigTester/1.0"})
            with urllib.request.urlopen(req, timeout=6) as resp:
                return json.loads(resp.read().decode("utf-8", errors="replace"))
        except Exception:
            return None

    def _from_ipwhois(self, ip: str) -> Optional[GeoInfo]:
        data = self._get_json(f"https://ipwho.is/{ip}")
        if not data or not data.get("success"):
            return None
        cc = str(data.get("country_code", "")).upper()
        conn = data.get("connection") or {}
        tz = (data.get("timezone") or {}).get("id", "")
        asn = f"AS{conn['asn']}" if conn.get("asn") else ""
        return GeoInfo(
            ip=ip,
            country_code=cc,
            country_persian=country_to_persian(cc, data.get("country")),
            flag_emoji=country_to_flag(cc),
            city=str(data.get("city") or "نامشخص"),
            region=str(data.get("region") or ""),
            isp=str(conn.get("isp") or conn.get("org") or "نامشخص"),
            asn=asn,
            timezone=str(tz),
            lat=data.get("latitude"),
            lon=data.get("longitude"),
        )

    def _from_freeipapi(self, ip: str) -> Optional[GeoInfo]:
        data = self._get_json(f"https://freeipapi.com/api/json/{ip}")
        if not data or not data.get("countryCode"):
            return None
        cc = str(data["countryCode"]).upper()
        asn_raw = str(data.get("asn") or "").strip()
        asn = f"AS{asn_raw}" if asn_raw and not asn_raw.upper().startswith("AS") else asn_raw
        tzs = data.get("timeZones") or []
        return GeoInfo(
            ip=ip,
            country_code=cc,
            country_persian=country_to_persian(cc, data.get("countryName")),
            flag_emoji=country_to_flag(cc),
            city=str(data.get("cityName") or "نامشخص"),
            region=str(data.get("regionName") or ""),
            isp=str(data.get("asnOrganization") or "نامشخص"),
            asn=asn,
            timezone=str(tzs[0]) if tzs else "",
            lat=data.get("latitude"),
            lon=data.get("longitude"),
        )

    def _from_ipinfo(self, ip: str) -> Optional[GeoInfo]:
        data = self._get_json(f"https://ipinfo.io/{ip}/json")
        if not data or not data.get("country"):
            return None
        cc = str(data["country"]).upper()
        org = str(data.get("org") or "")
        if org.startswith("AS") and " " in org:
            asn, isp = org.split(" ", 1)
        else:
            asn, isp = "", org or "نامشخص"
        loc = str(data.get("loc") or "").split(",")
        lat = float(loc[0]) if len(loc) == 2 and loc[0] else None
        lon = float(loc[1]) if len(loc) == 2 and loc[1] else None
        return GeoInfo(
            ip=ip,
            country_code=cc,
            country_persian=country_to_persian(cc, cc),
            flag_emoji=country_to_flag(cc),
            city=str(data.get("city") or "نامشخص"),
            region=str(data.get("region") or ""),
            isp=isp,
            asn=asn,
            timezone=str(data.get("timezone") or ""),
            lat=lat,
            lon=lon,
        )


def make_diagnostic_ssl_context() -> ssl.SSLContext:
    ctx = ssl.create_default_context()
    ctx.check_hostname = False
    ctx.verify_mode = ssl.CERT_NONE
    return ctx


SSL_DIAG_CONTEXT = make_diagnostic_ssl_context()


def run_node_test(
    cfg: ParsedConfig,
    mode: TestMode,
    timeout_sec: float,
    probes: int,
    geo_client: GeoIpClient,
) -> TestResult:
    is_ip = bool(IP_LITERAL_RE.match(cfg.host.strip()))
    try:
        t0 = time.perf_counter()
        infos = socket.getaddrinfo(cfg.host.strip(), cfg.port, type=socket.SOCK_STREAM)
        ipv4 = [i for i in infos if i[0] == socket.AF_INET]
        chosen = ipv4[0] if ipv4 else infos[0]
        resolved_ip = chosen[4][0]
        dns_ms = 0 if is_ip else max(1, int((time.perf_counter() - t0) * 1000))
    except socket.gaierror:
        return TestResult(cfg, "FAILED", error="خطای DNS: دامنه پیدا نشد")
    except Exception as e:
        return TestResult(cfg, "FAILED", error=f"خطای شبکه: {type(e).__name__}")

    geo = geo_client.lookup(resolved_ip)

    if cfg.protocol in UDP_PROTOCOLS:
        return TestResult(
            cfg,
            "UDP_CHECK",
            resolved_ip=resolved_ip,
            dns_ms=dns_ms,
            geo=geo,
            error="پروتکل UDP (تست DNS و لوکیشن انجام شد)",
        )

    latencies: List[int] = []
    last_err: Optional[str] = None
    for attempt in range(max(1, min(5, probes))):
        sock = socket.socket(chosen[0], socket.SOCK_STREAM)
        sock.settimeout(timeout_sec)
        try:
            t1 = time.perf_counter()
            sock.connect(chosen[4])
            latencies.append(max(1, int((time.perf_counter() - t1) * 1000)))
        except socket.timeout:
            last_err = "تایم‌اوت (بدون پاسخ)"
        except ConnectionRefusedError:
            last_err = "اتصال رد شد (پورت بسته)"
            if attempt == 0 and not latencies:
                break
        except Exception as e:
            last_err = str(e)[:48] or "خطای اتصال TCP"
        finally:
            try:
                sock.close()
            except Exception:
                pass

    if not latencies:
        return TestResult(
            cfg,
            "FAILED",
            resolved_ip=resolved_ip,
            dns_ms=dns_ms,
            total_probes=probes,
            geo=geo,
            error=last_err or "مهلت پاسخ تمام شد",
        )

    min_ping = min(latencies)
    avg_ping = int(sum(latencies) / len(latencies))
    if len(latencies) >= 2:
        diffs = [abs(latencies[i] - latencies[i - 1]) for i in range(1, len(latencies))]
        jitter = int(sum(diffs) / len(diffs))
    else:
        jitter = 0

    if mode == TestMode.TCP:
        return TestResult(
            cfg, "ONLINE", resolved_ip=resolved_ip, dns_ms=dns_ms,
            min_ping_ms=min_ping, avg_ping_ms=avg_ping, jitter_ms=jitter,
            success_probes=len(latencies), total_probes=probes, geo=geo,
        )

    # Real / Both: TLS/SNI handshake + HTTP HEAD probe
    is_tls = cfg.security in ("tls", "reality") or cfg.port == 443
    host_hdr = cfg.sni.strip() if cfg.sni else cfg.host.strip()
    sni_host = None if IP_LITERAL_RE.match(host_hdr) else host_hdr

    tls_ms: Optional[int] = None
    tls_ok: Optional[bool] = None
    real_ms: Optional[int] = None
    http_code: Optional[int] = None

    if is_tls:
        raw_s: Optional[socket.socket] = None
        ssl_s: Optional[ssl.SSLSocket] = None
        try:
            total_start = time.perf_counter()
            raw_s = socket.socket(chosen[0], socket.SOCK_STREAM)
            raw_s.settimeout(timeout_sec)
            raw_s.connect(chosen[4])
            t_tls = time.perf_counter()
            ssl_s = SSL_DIAG_CONTEXT.wrap_socket(raw_s, server_hostname=sni_host)
            tls_ms = max(1, int((time.perf_counter() - t_tls) * 1000))
            tls_ok = True
            real_ms = max(1, int((time.perf_counter() - total_start) * 1000))
            try:
                ssl_s.settimeout(min(timeout_sec, 2.5))
                req = f"HEAD / HTTP/1.1\r\nHost: {host_hdr}\r\nUser-Agent: Mozilla/5.0\r\nConnection: close\r\n\r\n"
                ssl_s.sendall(req.encode("ascii"))
                first = ssl_s.recv(256).decode("ascii", errors="ignore").splitlines()
                if first:
                    m = HTTP_STATUS_RE.search(first[0])
                    if m:
                        http_code = int(m.group(1))
                        real_ms = max(1, int((time.perf_counter() - total_start) * 1000))
            except Exception:
                pass
        except Exception:
            tls_ok = False
        finally:
            for s in (ssl_s, raw_s):
                if s is not None:
                    try:
                        s.close()
                    except Exception:
                        pass
    elif cfg.transport in ("ws", "http", "xhttp") or cfg.port in (80, 8080, 8880, 2052, 2082):
        sock = socket.socket(chosen[0], socket.SOCK_STREAM)
        sock.settimeout(min(timeout_sec, 2.5))
        try:
            t_http = time.perf_counter()
            sock.connect(chosen[4])
            req = f"HEAD / HTTP/1.1\r\nHost: {host_hdr}\r\nUser-Agent: Mozilla/5.0\r\nConnection: close\r\n\r\n"
            sock.sendall(req.encode("ascii"))
            first = sock.recv(256).decode("ascii", errors="ignore").splitlines()
            real_ms = max(1, int((time.perf_counter() - t_http) * 1000))
            if first:
                m = HTTP_STATUS_RE.search(first[0])
                if m:
                    http_code = int(m.group(1))
        except Exception:
            real_ms = avg_ping
        finally:
            try:
                sock.close()
            except Exception:
                pass
    else:
        real_ms = avg_ping

    status = "ONLINE"
    err = None
    if mode == TestMode.REAL and is_tls and tls_ok is False:
        status = "FAILED"
        err = "پورت TCP باز است اما هندشیک TLS/SNI ناموفق بود"

    return TestResult(
        cfg, status, resolved_ip=resolved_ip, dns_ms=dns_ms,
        min_ping_ms=min_ping, avg_ping_ms=avg_ping, jitter_ms=jitter,
        success_probes=len(latencies), total_probes=probes,
        tls_ms=tls_ms, tls_verified=tls_ok, real_ping_ms=real_ms,
        http_status=http_code, geo=geo, error=err,
    )


# ---------------------------------------------------------------------------
# Background Qt Worker
# ---------------------------------------------------------------------------

class ScanWorker(QObject):
    progress = pyqtSignal(int, int)
    result_ready = pyqtSignal(object)
    status_text = pyqtSignal(str)
    finished = pyqtSignal()
    error = pyqtSignal(str)

    def __init__(
        self,
        raw_input: str,
        mode: TestMode,
        timeout_sec: float,
        concurrency: int,
        probes: int,
    ) -> None:
        super().__init__()
        self.raw_input = raw_input
        self.mode = mode
        self.timeout_sec = timeout_sec
        self.concurrency = concurrency
        self.probes = probes
        self._cancel = threading.Event()
        self._geo = GeoIpClient()

    def stop(self) -> None:
        self._cancel.set()

    def run(self) -> None:
        try:
            text = self.raw_input.strip()
            if is_subscription_url(text):
                self.status_text.emit("در حال دریافت لینک اشتراک…")
                title, configs, meta = fetch_subscription(text)
                suffix = f" ({meta})" if meta else ""
                self.status_text.emit(f"{len(configs)} کانفیگ از «{title}» دریافت شد{suffix}")
            else:
                configs = parse_batch(text)
                if not configs:
                    self.error.emit("هیچ کانفیگ معتبری شناسایی نشد. فرمت URI، JSON یا لینک اشتراک را بررسی کنید.")
                    self.finished.emit()
                    return

            total = len(configs)
            done = 0
            self.progress.emit(0, total)

            with concurrent.futures.ThreadPoolExecutor(max_workers=self.concurrency) as pool:
                futures = {
                    pool.submit(run_node_test, cfg, self.mode, self.timeout_sec, self.probes, self._geo): cfg
                    for cfg in configs
                }
                for fut in concurrent.futures.as_completed(futures):
                    if self._cancel.is_set():
                        for f in futures:
                            f.cancel()
                        break
                    try:
                        res = fut.result()
                    except Exception as e:
                        res = TestResult(futures[fut], "FAILED", error=str(e))
                    done += 1
                    self.result_ready.emit(res)
                    self.progress.emit(done, total)

            if self._cancel.is_set():
                self.status_text.emit(f"اسکن متوقف شد ({done} از {total})")
            else:
                self.status_text.emit(f"تست {total} کانفیگ با موفقیت کامل شد.")
        except Exception as e:
            self.error.emit(str(e))
        finally:
            self.finished.emit()


# ---------------------------------------------------------------------------
# Modern Dark Radar UI (PyQt6)
# ---------------------------------------------------------------------------

DARK_QSS = """
QMainWindow, QDialog, QWidget {
    background-color: #0B1120;
    color: #F1F5F9;
    font-family: "Segoe UI", "Vazirmatn", "Tahoma", sans-serif;
    font-size: 13px;
}
QFrame#Card {
    background-color: #131C31;
    border: 1px solid #263554;
    border-radius: 14px;
}
QFrame#StatBox {
    background-color: #131C31;
    border: 1px solid #263554;
    border-radius: 12px;
}
QPlainTextEdit {
    background-color: #0B1120;
    border: 1px solid #263554;
    border-radius: 10px;
    padding: 8px;
    color: #E2E8F0;
    font-family: "Cascadia Code", "Consolas", monospace;
    font-size: 12px;
}
QPlainTextEdit:focus {
    border-color: #22D3EE;
}
QPushButton {
    background-color: #1B2742;
    color: #F1F5F9;
    border: 1px solid #263554;
    border-radius: 10px;
    padding: 8px 14px;
    font-weight: 600;
}
QPushButton:hover {
    background-color: #233356;
}
QPushButton#Primary {
    background-color: #22D3EE;
    color: #04222A;
    border: none;
    padding: 9px 20px;
}
QPushButton#Primary:hover {
    background-color: #38BDF8;
}
QPushButton#Danger {
    background-color: #FB7185;
    color: #330815;
    border: none;
    padding: 9px 20px;
}
QComboBox, QSpinBox {
    background-color: #0B1120;
    border: 1px solid #263554;
    border-radius: 8px;
    padding: 5px 10px;
    color: #F1F5F9;
}
QProgressBar {
    background-color: #1B2742;
    border: none;
    border-radius: 4px;
    height: 7px;
    text-align: center;
}
QProgressBar::chunk {
    background-color: #22D3EE;
    border-radius: 4px;
}
QTableWidget {
    background-color: #131C31;
    border: 1px solid #263554;
    border-radius: 12px;
    gridline-color: #1E2B45;
    selection-background-color: #0E3A4A;
    selection-color: #A5F3FC;
}
QHeaderView::section {
    background-color: #1B2742;
    color: #CBD5E1;
    border: none;
    border-bottom: 1px solid #263554;
    padding: 8px;
    font-weight: 600;
}
QRadioButton {
    spacing: 6px;
    color: #CBD5E1;
}
QRadioButton::indicator:checked {
    background-color: #22D3EE;
    border: 2px solid #0E3A4A;
    border-radius: 6px;
}
"""


class DetailDialog(QDialog):
    def __init__(self, res: TestResult, parent: Optional[QWidget] = None) -> None:
        super().__init__(parent)
        self.setWindowTitle(f"جزئیات کانفیگ — {res.config.remark}")
        self.resize(560, 520)
        self.setLayoutDirection(Qt.LayoutDirection.RightToLeft)

        layout = QVBoxLayout(self)
        layout.setSpacing(10)

        geo = res.geo
        loc_line = f"{geo.flag_emoji} {geo.country_persian} · {geo.city}" if geo else "نامشخص"
        header = QLabel(f"<b>{res.config.remark}</b><br><span style='color:#22D3EE'>{loc_line}</span>")
        header.setTextFormat(Qt.TextFormat.RichText)
        header.setStyleSheet("font-size: 15px;")
        layout.addWidget(header)

        rows = [
            ("وضعیت", res.status if not res.error else f"{res.status} — {res.error}"),
            ("پروتکل / انتقال / امنیت", f"{res.config.protocol} · {res.config.transport.upper()} · {res.config.security.upper()}"),
            ("آدرس اصلی", f"{res.config.host}:{res.config.port}"),
            ("IP واقعی", res.resolved_ip or "—"),
            ("زمان DNS", f"{res.dns_ms} ms" if res.dns_ms is not None else "—"),
            ("پینگ TCP (بهترین / میانگین / جیتر)", f"{res.min_ping_ms} / {res.avg_ping_ms} / {res.jitter_ms} ms" if res.min_ping_ms is not None else "—"),
            ("تست واقعی (TLS/HTTP)", f"{res.real_ping_ms} ms" if res.real_ping_ms is not None else "—"),
            ("هندشیک TLS", f"{res.tls_ms} ms" if res.tls_ms is not None else ("ناموفق" if res.tls_verified is False else "—")),
            ("کد پاسخ HTTP", f"HTTP {res.http_status}" if res.http_status else "—"),
            ("SNI / Host", res.config.sni or "—"),
            ("سرویس‌دهنده (ISP)", f"{geo.asn} · {geo.isp}".strip(" ·") if geo else "—"),
            ("منطقه زمانی", geo.timezone if geo else "—"),
        ]
        info_card = QFrame()
        info_card.setObjectName("Card")
        card_layout = QVBoxLayout(info_card)
        for label, value in rows:
            r = QHBoxLayout()
            k = QLabel(label)
            k.setStyleSheet("color:#94A3B8;")
            v = QLabel(str(value))
            v.setTextInteractionFlags(Qt.TextInteractionFlag.TextSelectableByMouse)
            r.addWidget(k)
            r.addStretch()
            r.addWidget(v)
            card_layout.addLayout(r)
        layout.addWidget(info_card)

        raw_box = QPlainTextEdit()
        raw_box.setReadOnly(True)
        raw_box.setPlainText(res.config.raw_uri)
        raw_box.setMaximumHeight(110)
        layout.addWidget(raw_box)

        btn_row = QHBoxLayout()
        copy_btn = QPushButton("کپی کانفیگ")
        copy_btn.setObjectName("Primary")
        copy_btn.clicked.connect(lambda: QApplication.clipboard().setText(res.config.raw_uri))
        close_btn = QPushButton("بستن")
        close_btn.clicked.connect(self.accept)
        btn_row.addWidget(copy_btn)
        btn_row.addStretch()
        btn_row.addWidget(close_btn)
        layout.addLayout(btn_row)


class MainWindow(QMainWindow):
    def __init__(self) -> None:
        super().__init__()
        self.setWindowTitle("Config Tester — اسکنر و تستر واقعی کانفیگ")
        self.resize(1120, 740)
        self.setLayoutDirection(Qt.LayoutDirection.RightToLeft)

        self._results: List[TestResult] = []
        self._thread: Optional[QThread] = None
        self._worker: Optional[ScanWorker] = None

        root = QWidget()
        self.setCentralWidget(root)
        main = QVBoxLayout(root)
        main.setContentsMargins(16, 14, 16, 14)
        main.setSpacing(12)

        # Header
        hdr = QLabel("<b>Config Tester</b> &nbsp;<span style='color:#94A3B8; font-size:12px;'>اسکنر واقعی کانفیگ‌ها، JSON و لینک‌های اشتراک همراه با تشخیص لوکیشن</span>")
        hdr.setTextFormat(Qt.TextFormat.RichText)
        hdr.setStyleSheet("font-size: 20px;")
        main.addWidget(hdr)

        # Input Card
        card = QFrame()
        card.setObjectName("Card")
        c_layout = QVBoxLayout(card)
        c_layout.setContentsMargins(14, 12, 14, 12)
        c_layout.setSpacing(10)

        self.input_box = QPlainTextEdit()
        self.input_box.setPlaceholderText(
            "لینک اشتراک (https://...) یا کانفیگ‌های vless:// · vmess:// · trojan:// · ss:// · hy2:// · JSON (Xray/Sing-box) را اینجا وارد کنید…"
        )
        self.input_box.setMaximumHeight(110)
        self.input_box.setLayoutDirection(Qt.LayoutDirection.LeftToRight)
        c_layout.addWidget(self.input_box)

        ctrl_row = QHBoxLayout()
        ctrl_row.setSpacing(10)

        # Test Mode radio group
        mode_lbl = QLabel("حالت تست:")
        mode_lbl.setStyleSheet("color:#94A3B8;")
        ctrl_row.addWidget(mode_lbl)
        self.mode_group = QButtonGroup(self)
        self.rb_both = QRadioButton("هر دو (واقعی + TCP)")
        self.rb_real = QRadioButton("تست واقعی")
        self.rb_tcp = QRadioButton("تست TCP")
        self.rb_both.setChecked(True)
        for rb in (self.rb_both, self.rb_real, self.rb_tcp):
            self.mode_group.addButton(rb)
            ctrl_row.addWidget(rb)

        ctrl_row.addStretch()

        ctrl_row.addWidget(QLabel("مهلت (ثانیه):"))
        self.timeout_spin = QSpinBox()
        self.timeout_spin.setRange(1, 10)
        self.timeout_spin.setValue(4)
        ctrl_row.addWidget(self.timeout_spin)

        ctrl_row.addWidget(QLabel("هم‌زمان:"))
        self.threads_spin = QSpinBox()
        self.threads_spin.setRange(2, 32)
        self.threads_spin.setValue(10)
        ctrl_row.addWidget(self.threads_spin)

        ctrl_row.addWidget(QLabel("پینگ:"))
        self.probes_spin = QSpinBox()
        self.probes_spin.setRange(1, 5)
        self.probes_spin.setValue(3)
        ctrl_row.addWidget(self.probes_spin)
        c_layout.addLayout(ctrl_row)

        btn_row = QHBoxLayout()
        self.scan_btn = QPushButton("▶  اسکن و تست")
        self.scan_btn.setObjectName("Primary")
        self.scan_btn.clicked.connect(self.start_scan)
        self.stop_btn = QPushButton("■  توقف")
        self.stop_btn.setObjectName("Danger")
        self.stop_btn.setVisible(False)
        self.stop_btn.clicked.connect(self.stop_scan)
        paste_btn = QPushButton("جای‌گذاری")
        paste_btn.clicked.connect(lambda: self.input_box.setPlainText(QApplication.clipboard().text()))
        clear_btn = QPushButton("پاک کردن")
        clear_btn.clicked.connect(self.clear_all)
        btn_row.addWidget(self.scan_btn)
        btn_row.addWidget(self.stop_btn)
        btn_row.addWidget(paste_btn)
        btn_row.addWidget(clear_btn)
        btn_row.addStretch()

        self.status_lbl = QLabel("آماده برای اسکن")
        self.status_lbl.setStyleSheet("color:#94A3B8;")
        btn_row.addWidget(self.status_lbl)
        c_layout.addLayout(btn_row)

        self.progress = QProgressBar()
        self.progress.setVisible(False)
        c_layout.addWidget(self.progress)
        main.addWidget(card)

        # Stats + Filter + Export bar
        stats_row = QHBoxLayout()
        stats_row.setSpacing(10)
        self.lbl_total = self._make_stat("کل", "0", "#22D3EE")
        self.lbl_online = self._make_stat("سالم", "0", "#34D399")
        self.lbl_failed = self._make_stat("ناموفق", "0", "#FB7185")
        self.lbl_countries = self._make_stat("کشور", "0", "#FBBF24")
        for box in (self.lbl_total[0], self.lbl_online[0], self.lbl_failed[0], self.lbl_countries[0]):
            stats_row.addWidget(box)

        stats_row.addStretch()
        self.filter_combo = QComboBox()
        self.filter_combo.addItems(["همه", "سالم", "ناموفق", "UDP"])
        self.filter_combo.currentIndexChanged.connect(self.refresh_table)
        stats_row.addWidget(QLabel("فیلتر:"))
        stats_row.addWidget(self.filter_combo)

        self.country_combo = QComboBox()
        self.country_combo.addItem("همه کشورها", None)
        self.country_combo.currentIndexChanged.connect(self.refresh_table)
        stats_row.addWidget(self.country_combo)

        copy_ok_btn = QPushButton("کپی سالم‌ها")
        copy_ok_btn.clicked.connect(self.copy_healthy)
        export_btn = QPushButton("خروجی CSV")
        export_btn.clicked.connect(self.export_csv)
        stats_row.addWidget(copy_ok_btn)
        stats_row.addWidget(export_btn)
        main.addLayout(stats_row)

        # Results table
        self.table = QTableWidget(0, 9)
        self.table.setHorizontalHeaderLabels([
            "وضعیت", "کشور / شهر", "نام کانفیگ", "پروتکل",
            "TCP (ms)", "واقعی (ms)", "TLS / HTTP", "IP واقعی", "ISP / ASN",
        ])
        self.table.setEditTriggers(QTableWidget.EditTrigger.NoEditTriggers)
        self.table.setSelectionBehavior(QTableWidget.SelectionBehavior.SelectRows)
        self.table.verticalHeader().setVisible(False)
        self.table.setAlternatingRowColors(False)
        header = self.table.horizontalHeader()
        header.setSectionResizeMode(2, QHeaderView.ResizeMode.Stretch)
        header.setSectionResizeMode(8, QHeaderView.ResizeMode.Stretch)
        self.table.cellDoubleClicked.connect(self.open_detail)
        main.addWidget(self.table, stretch=1)

    def _make_stat(self, title: str, value: str, color: str) -> Tuple[QFrame, QLabel]:
        f = QFrame()
        f.setObjectName("StatBox")
        lay = QHBoxLayout(f)
        lay.setContentsMargins(14, 7, 14, 7)
        t = QLabel(title)
        t.setStyleSheet("color:#94A3B8;")
        v = QLabel(value)
        v.setStyleSheet(f"color:{color}; font-weight:700; font-size:15px;")
        lay.addWidget(t)
        lay.addWidget(v)
        return f, v

    def _selected_mode(self) -> TestMode:
        if self.rb_real.isChecked():
            return TestMode.REAL
        if self.rb_tcp.isChecked():
            return TestMode.TCP
        return TestMode.BOTH

    def start_scan(self) -> None:
        raw = self.input_box.toPlainText().strip()
        if not raw:
            QMessageBox.information(self, "Config Tester", "لطفاً یک کانفیگ، متن JSON یا لینک اشتراک وارد کنید.")
            return
        self._results.clear()
        self.refresh_table()
        self.scan_btn.setVisible(False)
        self.stop_btn.setVisible(True)
        self.progress.setVisible(True)
        self.progress.setValue(0)
        self.status_lbl.setText("در حال آماده‌سازی…")

        self._thread = QThread()
        self._worker = ScanWorker(
            raw_input=raw,
            mode=self._selected_mode(),
            timeout_sec=float(self.timeout_spin.value()),
            concurrency=self.threads_spin.value(),
            probes=self.probes_spin.value(),
        )
        self._worker.moveToThread(self._thread)
        self._thread.started.connect(self._worker.run)
        self._worker.progress.connect(self._on_progress)
        self._worker.result_ready.connect(self._on_result)
        self._worker.status_text.connect(self.status_lbl.setText)
        self._worker.error.connect(lambda msg: QMessageBox.warning(self, "خطا", msg))
        self._worker.finished.connect(self._on_finished)
        self._thread.start()

    def stop_scan(self) -> None:
        if self._worker:
            self._worker.stop()

    def _on_progress(self, done: int, total: int) -> None:
        self.progress.setMaximum(max(1, total))
        self.progress.setValue(done)
        self.status_lbl.setText(f"پیشرفت اسکن: {done} از {total}")

    def _on_result(self, res: TestResult) -> None:
        self._results.append(res)
        self._update_country_combo()
        self.refresh_table()

    def _on_finished(self) -> None:
        self.scan_btn.setVisible(True)
        self.stop_btn.setVisible(False)
        self.progress.setVisible(False)
        if self._thread:
            self._thread.quit()
            self._thread.wait(2000)
            self._thread = None
            self._worker = None

    def _update_country_combo(self) -> None:
        current = self.country_combo.currentData()
        countries = {}
        for r in self._results:
            if r.geo and r.geo.country_code:
                countries[r.geo.country_code] = f"{r.geo.flag_emoji} {r.geo.country_persian}"
        self.country_combo.blockSignals(True)
        self.country_combo.clear()
        self.country_combo.addItem("همه کشورها", None)
        for cc, label in sorted(countries.items(), key=lambda x: x[1]):
            self.country_combo.addItem(label, cc)
        idx = self.country_combo.findData(current)
        self.country_combo.setCurrentIndex(max(0, idx))
        self.country_combo.blockSignals(False)

    def _filtered_results(self) -> List[TestResult]:
        status_idx = self.filter_combo.currentIndex()
        selected_cc = self.country_combo.currentData()
        items: List[TestResult] = []
        for r in self._results:
            if selected_cc and (not r.geo or r.geo.country_code != selected_cc):
                continue
            if status_idx == 1 and r.status != "ONLINE":
                continue
            if status_idx == 2 and r.status != "FAILED":
                continue
            if status_idx == 3 and r.status != "UDP_CHECK":
                continue
            items.append(r)

        def sort_key(x: TestResult) -> Tuple[int, int]:
            rank = {"ONLINE": 0, "UDP_CHECK": 1, "FAILED": 2}.get(x.status, 3)
            ping = x.min_ping_ms if x.min_ping_ms is not None else 999999
            return rank, ping

        items.sort(key=sort_key)
        return items

    def refresh_table(self) -> None:
        total = len(self._results)
        online = sum(1 for r in self._results if r.status == "ONLINE")
        failed = sum(1 for r in self._results if r.status == "FAILED")
        cc_count = len({r.geo.country_code for r in self._results if r.geo and r.geo.country_code})
        self.lbl_total[1].setText(str(total))
        self.lbl_online[1].setText(str(online))
        self.lbl_failed[1].setText(str(failed))
        self.lbl_countries[1].setText(str(cc_count))

        items = self._filtered_results()
        self.table.setRowCount(len(items))
        for row, r in enumerate(items):
            status_text = {"ONLINE": "سالم", "UDP_CHECK": "UDP", "FAILED": "قطع"}.get(r.status, r.status)
            status_item = QTableWidgetItem(status_text)
            if r.status == "ONLINE":
                status_item.setForeground(QColor("#34D399"))
            elif r.status == "UDP_CHECK":
                status_item.setForeground(QColor("#FBBF24"))
            else:
                status_item.setForeground(QColor("#FB7185"))

            loc = f"{r.geo.flag_emoji} {r.geo.country_persian} · {r.geo.city}" if r.geo else "—"
            tcp_txt = f"{r.min_ping_ms} ms" if r.min_ping_ms is not None else "—"
            real_txt = f"{r.real_ping_ms} ms" if r.real_ping_ms is not None else "—"
            tls_parts = []
            if r.tls_ms is not None:
                tls_parts.append(f"TLS {r.tls_ms}")
            elif r.tls_verified is False:
                tls_parts.append("TLS ✗")
            if r.http_status:
                tls_parts.append(f"HTTP {r.http_status}")
            tls_txt = " · ".join(tls_parts) if tls_parts else "—"
            isp_txt = f"{r.geo.asn} {r.geo.isp}".strip() if r.geo else "—"

            vals = [
                status_item,
                QTableWidgetItem(loc),
                QTableWidgetItem(r.config.remark),
                QTableWidgetItem(r.config.protocol),
                QTableWidgetItem(tcp_txt),
                QTableWidgetItem(real_txt),
                QTableWidgetItem(tls_txt),
                QTableWidgetItem(r.resolved_ip or r.config.host),
                QTableWidgetItem(isp_txt),
            ]
            for col, item in enumerate(vals):
                item.setData(Qt.ItemDataRole.UserRole, r)
                self.table.setItem(row, col, item)

    def open_detail(self, row: int, _col: int) -> None:
        item = self.table.item(row, 0)
        if not item:
            return
        res = item.data(Qt.ItemDataRole.UserRole)
        if isinstance(res, TestResult):
            DetailDialog(res, self).exec()

    def copy_healthy(self) -> None:
        healthy = [r.config.raw_uri for r in self._filtered_results() if r.status == "ONLINE"]
        if not healthy:
            QMessageBox.information(self, "Config Tester", "کانفیگ سالمی برای کپی وجود ندارد.")
            return
        QApplication.clipboard().setText("\n".join(healthy))
        self.status_lbl.setText(f"{len(healthy)} کانفیگ سالم کپی شد.")

    def export_csv(self) -> None:
        items = self._filtered_results()
        if not items:
            QMessageBox.information(self, "Config Tester", "نتیجه‌ای برای خروجی گرفتن وجود ندارد.")
            return
        path, _ = QFileDialog.getSaveFileName(self, "ذخیره گزارش CSV", "ConfigTester-Report.csv", "CSV Files (*.csv)")
        if not path:
            return
        with open(path, "w", newline="", encoding="utf-8-sig") as f:
            writer = csv.writer(f)
            writer.writerow(["Status", "Country", "City", "Remark", "Protocol", "Host", "Port", "IP", "TCP_ms", "Real_ms", "TLS_ms", "HTTP", "ISP", "ASN", "Raw"])
            for r in items:
                writer.writerow([
                    r.status,
                    r.geo.country_persian if r.geo else "",
                    r.geo.city if r.geo else "",
                    r.config.remark,
                    r.config.protocol,
                    r.config.host,
                    r.config.port,
                    r.resolved_ip or "",
                    r.min_ping_ms or "",
                    r.real_ping_ms or "",
                    r.tls_ms or "",
                    r.http_status or "",
                    r.geo.isp if r.geo else "",
                    r.geo.asn if r.geo else "",
                    r.config.raw_uri,
                ])
        self.status_lbl.setText("گزارش CSV ذخیره شد.")

    def clear_all(self) -> None:
        self.stop_scan()
        self.input_box.clear()
        self._results.clear()
        self._update_country_combo()
        self.refresh_table()
        self.status_lbl.setText("پاکسازی انجام شد.")


def resource_path(relative: str) -> str:
    base = getattr(sys, "_MEIPASS", os.path.dirname(os.path.abspath(__file__)))
    return os.path.join(base, relative)


def main() -> None:
    app = QApplication(sys.argv)
    app.setStyleSheet(DARK_QSS)
    app.setFont(QFont("Segoe UI", 10))
    icon_file = resource_path("app_icon.ico")
    if os.path.exists(icon_file):
        app.setWindowIcon(QIcon(icon_file))
    win = MainWindow()
    win.show()
    sys.exit(app.exec())


if __name__ == "__main__":
    main()
