"""Proves scripts/check-image-digests.py fails on a tag-only image and passes a pinned one (matrix 26d)."""

import importlib.util
import unittest
from pathlib import Path

SCRIPT = Path(__file__).with_name("check-image-digests.py")
spec = importlib.util.spec_from_file_location("check_image_digests", SCRIPT)
checker = importlib.util.module_from_spec(spec)
spec.loader.exec_module(checker)

DIGEST = "@sha256:" + "a" * 64


class Dockerfiles(unittest.TestCase):
    def check(self, text):
        return checker.violations("backend/x/Dockerfile", text)

    def test_tag_only_base_image_fails(self):
        self.assertEqual(self.check("FROM node:22-alpine AS builder\n"), [(1, "node:22-alpine")])

    def test_pinned_image_and_stage_references_pass(self):
        self.assertEqual(self.check(
            f"FROM node:22{DIGEST} AS builder\nRUN a && \\\n  b\nFROM --platform=linux/amd64 node:22{DIGEST} AS runtime\n"
            "COPY --from=builder /a /a\nCOPY --chown=node --from=0 /b /b\nFROM runtime\nFROM scratch\n"), [])

    def test_copy_from_an_external_image_fails(self):
        self.assertEqual(self.check(f"FROM node:22{DIGEST}\nCOPY --from=busybox:1 /a /a\n"), [(2, "busybox:1")])

    def test_a_build_context_named_in_compose_is_not_an_image(self):
        contexts = checker.named_contexts(
            "    build:\n      additional_contexts:\n        theme-src: ../theme\n      args:\n        busybox: 1\n")
        self.assertEqual(contexts, {"theme-src"})
        self.assertEqual(checker.violations(
            "Dockerfile", f"FROM node:22{DIGEST}\nCOPY --from=theme-src /a /a\nCOPY --from=busybox /b /b\n", contexts),
            [(3, "busybox")])

    def test_a_variable_or_a_short_digest_is_not_a_pin(self):
        self.assertEqual(self.check("ARG BASE\nFROM $BASE\nFROM node@sha256:abc\n"),
                         [(2, "$BASE"), (3, "node@sha256:abc")])


class ComposeFiles(unittest.TestCase):
    def check(self, text):
        return checker.violations("backend/docker-compose.yml", text)

    def test_tag_only_image_fails(self):
        self.assertEqual(self.check("services:\n  db:\n    image: mysql:8.0\n"), [(3, "mysql:8.0")])

    def test_quoted_image_and_default_variable_fail(self):
        self.assertEqual(self.check('    image: "redis:7"\n    image: ${DB:-mysql:8.0}\n'),
                         [(1, "redis:7"), (2, "${DB:-mysql:8.0}")])

    def test_pinned_local_and_commented_images_pass(self):
        self.assertEqual(self.check(
            f"    image: mysql:8.0{DIGEST}\n    image: agricontract/pricing-service:local\n    # image: redis:7\n"), [])


class OtherFiles(unittest.TestCase):
    def test_are_not_read_as_compose(self):
        self.assertIsNone(checker.violations(".github/workflows/ci.yml", "    image: mysql:8.0\n"))


if __name__ == "__main__":
    unittest.main()
