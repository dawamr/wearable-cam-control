# Satu pintu untuk versi, build, dan rilis. Logika beratnya di scripts/release.sh.
SHELL := /bin/sh

.DEFAULT_GOAL := help

.PHONY: help version debug check release publish bundle clean-artifacts

help:
	@echo "Perintah:"
	@echo "  make version          versi dan versionCode sekarang, tag terakhir"
	@echo "  make debug            build kedua APK debug ke Artifacts/debug/"
	@echo "  make check            tes, ktlint, detekt, lint"
	@echo "  make release BUMP=patch|minor|major  build rilis bertanda lokal"
	@echo "  make publish          push tag dan buat draf rilis GitHub"
	@echo "  make bundle           AAB bertanda untuk Play Store (unggah manual)"
	@echo "  make clean-artifacts  hapus Artifacts/debug/"

version:
	@scripts/release.sh version

debug:
	@mkdir -p Artifacts/debug
	@DIRTY=""; git diff --quiet || DIRTY="-dirty"; \
	./scripts/gw assembleDebug; \
	SHA=$$(git rev-parse --short=7 HEAD); \
	cp -f app-phone/build/outputs/apk/debug/app-phone-debug.apk \
		"Artifacts/debug/wearcam-phone-0.1.0$${SHA}$${DIRTY}-debug.apk"; \
	cp -f app-wear/build/outputs/apk/debug/app-wear-debug.apk \
		"Artifacts/debug/wearcam-wear-0.1.0$${SHA}$${DIRTY}-debug.apk"; \
	ls -1 Artifacts/debug/

check:
	./scripts/gw testDebugUnitTest :shared:protocol:test ktlintCheck detekt lintDebug --max-workers=1 --no-parallel

release:
	@scripts/release.sh release

publish:
	@scripts/release.sh publish

bundle:
	@scripts/release.sh bundle

clean-artifacts:
	rm -rf Artifacts/debug
