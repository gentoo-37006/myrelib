import math
import re
import sys
import time
from email.utils import parsedate_to_datetime
from pathlib import Path
from urllib.error import HTTPError
from urllib.request import Request, urlopen
from xml.etree import ElementTree


RATE_LIMIT_DELAYS = (15, 45)
MAX_RATE_LIMIT_DELAY = 60


def rate_limit_delay(retry_after, fallback):
    if not retry_after:
        return fallback
    try:
        seconds = int(retry_after)
    except ValueError:
        try:
            seconds = math.ceil(parsedate_to_datetime(retry_after).timestamp() - time.time())
        except (ValueError, OverflowError, OSError):
            return fallback
    return max(fallback, seconds)


def published_versions(group, artifact):
    path = group.replace(".", "/")
    url = f"https://repo.maven.apache.org/maven2/{path}/{artifact}/maven-metadata.xml"
    request = Request(url, headers={"Cache-Control": "no-cache"})
    for attempt in range(len(RATE_LIMIT_DELAYS) + 1):
        try:
            with urlopen(request, timeout=30) as response:
                metadata = ElementTree.parse(response).getroot()
            break
        except HTTPError as error:
            if error.code == 404:
                error.close()
                return []
            if error.code != 429:
                raise
            retry_after = error.headers.get("Retry-After") if error.headers else None
            error.close()
            if attempt == len(RATE_LIMIT_DELAYS):
                raise SystemExit(
                    f"Maven Central is still rate-limiting version lookup for {group}:{artifact}. "
                    "Run the publish workflow again after the rate limit clears."
                ) from None
            delay = rate_limit_delay(retry_after, RATE_LIMIT_DELAYS[attempt])
            if delay > MAX_RATE_LIMIT_DELAY:
                raise SystemExit(
                    f"Maven Central asks to wait {delay}s before retrying version lookup for "
                    f"{group}:{artifact}. Run the publish workflow again after that delay."
                ) from None
            print(f"Maven Central rate-limited {group}:{artifact}. Retrying in {delay}s.", file=sys.stderr)
            time.sleep(delay)

    if metadata.findtext("{*}groupId") != group or metadata.findtext("{*}artifactId") != artifact:
        raise ValueError(f"Unexpected Maven metadata at {url}")
    return [node.text.strip() for node in metadata.findall("{*}versioning/{*}versions/{*}version")]


def next_version(major, versions):
    # Count legacy three-part releases so the next release sorts after them.
    release = re.compile(rf"{major}\.([0-9]+)(?:\.[0-9]+)?")
    minors = [int(match[1]) for version in versions if (match := release.fullmatch(version))]
    return f"{major}.{max(minors, default=-1) + 1}"


def main():
    properties = Path(__file__).resolve().parents[2] / "gradle.properties"
    settings = {}
    for line in properties.read_text(encoding="utf-8").splitlines():
        key, separator, value = line.partition("=")
        key = key.strip()
        if separator and key in ("myrelib_version", "GROUP"):
            settings[key] = value.strip()

    major = settings["myrelib_version"]
    group = settings["GROUP"]
    if not re.fullmatch(r"0|[1-9][0-9]*", major):
        raise ValueError("myrelib_version must be a non-negative integer")

    versions = [
        version
        for artifact in ("myrelib", "myrelib-processor", "myrelib-yb")
        for version in published_versions(group, artifact)
    ]
    print(next_version(major, versions))


if __name__ == "__main__":
    main()
