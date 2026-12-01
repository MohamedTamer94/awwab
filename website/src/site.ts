// Everything that will change when the site goes public lives here.

/**
 * Where the site lives. Until a domain is bought it is a GitHub project page, so every link needs the
 * "/awwab" base. With a domain: set SITE_ORIGIN to it and BASE to '' (GitHub then redirects the old address).
 */
export const SITE_ORIGIN = 'https://mohamedtamer94.github.io';
export const BASE = '/awwab';
/** The site's root address without a trailing slash; JSON-LD and canonical URLs build on it. */
export const SITE_URL = SITE_ORIGIN + BASE;
/** "/setup/" becomes "/awwab/setup/". Use it for every root-relative link and file. */
export const withBase = (path: string) => BASE + (path.startsWith('/') ? path : `/${path}`);

/** GitHub "owner/name". Blank until the repo is public: download buttons then show «قريبًا». */
export const REPO = 'MohamedTamer94/awwab';

/** Telegram channel URL, blank until it exists. */
export const TELEGRAM = 'https://t.me/awwab_app';

/** Telegram discussion group: questions, support and bug reports. */
export const TELEGRAM_GROUP = 'https://t.me/awwab_discussion';

export const MIN_ANDROID = '8';
export const LICENSE = 'GPL-3.0';

/** The setup video on YouTube. The site shows our own thumbnail and loads YouTube's player only after a click. */
export const YOUTUBE_ID = 'bjlo8b3dVMc';
export const YOUTUBE_URL = `https://youtu.be/${YOUTUBE_ID}`;
