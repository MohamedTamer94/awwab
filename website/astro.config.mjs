// @ts-check
import { defineConfig } from 'astro/config';
import sitemap from '@astrojs/sitemap';
import { SITE_ORIGIN, BASE } from './src/site.ts';
import { rehypeBaseLinks } from './src/lib/rehype-base.mjs';

// Arabic lives at the root; English will live under /en/ with the same page names.
export default defineConfig({
  site: SITE_ORIGIN,
  base: BASE || '/',
  markdown: { rehypePlugins: [[rehypeBaseLinks, { base: BASE }]] },
  devToolbar: { enabled: false },
  trailingSlash: 'always',
  build: { format: 'directory' },
  i18n: {
    locales: ['ar', 'en'],
    defaultLocale: 'ar',
    routing: { prefixDefaultLocale: false },
  },
  integrations: [
    sitemap({
      // The Fortress tool is a utility, not a page people search for.
      filter: (page) => !page.includes('/fortress/'),
      i18n: { defaultLocale: 'ar', locales: { ar: 'ar', en: 'en' } },
    }),
  ],
});
