import { REPO } from '../site';

// Read once at build time, so visitors' browsers never call GitHub. CI rebuilds the
// site when a release is published. Asset names follow update/UpdateLogic.kt:
// awwab-<version>-<flavor>.apk next to SHA256SUMS.

export type Apk = { flavor: 'arm64' | 'arm32'; name: string; url: string; size: number; sha256?: string };
export type Release = { tag: string; date: string; pageUrl: string; apks: Apk[] } | null;

let cached: Promise<Release> | undefined;

export function latestRelease(): Promise<Release> {
  cached ??= load();
  return cached;
}

async function load(): Promise<Release> {
  if (!REPO) return null;
  try {
    const headers: Record<string, string> = { Accept: 'application/vnd.github+json' };
    if (process.env.GITHUB_TOKEN) headers.Authorization = `Bearer ${process.env.GITHUB_TOKEN}`;
    const res = await fetch(`https://api.github.com/repos/${REPO}/releases/latest`, { headers });
    if (!res.ok) return null;
    const r = await res.json();
    const assets: { name: string; browser_download_url: string; size: number }[] = r.assets ?? [];
    const sumsAsset = assets.find((a) => a.name === 'SHA256SUMS');
    const sums = new Map<string, string>();
    if (sumsAsset) {
      const text = await (await fetch(sumsAsset.browser_download_url)).text();
      for (const line of text.split('\n')) {
        const [hash, file] = line.trim().split(/\s+\*?/);
        if (hash && file) sums.set(file, hash);
      }
    }
    const apks: Apk[] = (['arm64', 'arm32'] as const).flatMap((flavor) => {
      const a = assets.find((x) => x.name.startsWith('awwab-') && x.name.endsWith(`-${flavor}.apk`));
      return a ? [{ flavor, name: a.name, url: a.browser_download_url, size: a.size, sha256: sums.get(a.name) }] : [];
    });
    return { tag: r.tag_name, date: r.published_at, pageUrl: r.html_url, apks };
  } catch {
    return null;
  }
}

export const releasesPage = () => (REPO ? `https://github.com/${REPO}/releases/latest` : '');
