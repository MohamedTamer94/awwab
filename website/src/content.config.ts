import { defineCollection, z } from 'astro:content';
import { glob } from 'astro/loaders';

// Articles are Markdown files. `lang` lets an English translation sit beside the Arabic one later.
const articles = defineCollection({
  loader: glob({ pattern: '**/*.md', base: './src/content/articles' }),
  schema: z.object({
    title: z.string(),
    description: z.string(),
    lang: z.enum(['ar', 'en']).default('ar'),
    published: z.coerce.date(),
    updated: z.coerce.date().optional(),
    /** Shown on the article list. */
    excerpt: z.string(),
  }),
});

export const collections = { articles };
