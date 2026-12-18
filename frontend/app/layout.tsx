import type { Metadata } from "next";
import { cookies } from "next/headers";
import type { ReactNode } from "react";
import { LocaleProvider } from "./locale-provider";
import { localeCookie, messages, type Locale } from "./messages";
import "./globals.css";

async function getLocale(): Promise<Locale> {
  return (await cookies()).get(localeCookie)?.value === "en" ? "en" : "zh-CN";
}

export async function generateMetadata(): Promise<Metadata> {
  const copy = messages[await getLocale()];
  return { title: copy.pageTitle, description: copy.description };
}

export default async function RootLayout({ children }: { children: ReactNode }) {
  const locale = await getLocale();

  return (
    <html lang={locale}>
      <body><LocaleProvider initialLocale={locale}>{children}</LocaleProvider></body>
    </html>
  );
}
