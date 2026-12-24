import type { Metadata, Viewport } from "next";
import { DM_Sans, Mukta } from "next/font/google";
import ServiceWorkerRegister from "./components/ServiceWorkerRegister";
import { LOOK_SCRIPT } from "./lib/userdata";
import "./globals.css";

const dmSans = DM_Sans({
  variable: "--font-dm-sans",
  subsets: ["latin"],
});

const mukta = Mukta({
  variable: "--font-mukta",
  weight: ["400", "700"],
  subsets: ["devanagari"],
  preload: false, // most pages have no such letters; the browser gets it when one shows up
});

export const metadata: Metadata = {
  metadataBase: new URL("https://nsangeet.app"),
  title: {
    default: "WUBZ | Music. Unlimited.",
    template: "%s | WUBZ",
  },
  description:
    "WUBZ: a simple music player with 900+ Nepali, Hindi and English songs and synced lyrics. Created by Anushrut Ghimire.",
  applicationName: "WUBZ",
  authors: [{ name: "Anushrut Ghimire", url: "https://www.anushrut.com.np/" }],
  creator: "Anushrut Ghimire",
  publisher: "Anushrut Ghimire",
  category: "music",
  keywords: [
    "Nepali music",
    "Nepali radio",
    "WUBZ",
    "Nsangeet",
    "नेपाली संगीत",
    "रेडियो",
    "Nepali songs",
    "Sabin Rai",
    "John Rai",
    "Bartika Eam Rai",
    "Ankita Pun",
    "Sajjan Raj Vaidya",
    "Sushant KC",
    "Samir Shrestha",
    "Anushrut Ghimire",
  ],
  openGraph: {
    title: "WUBZ | Music. Unlimited.",
    description:
      "A simple music player — 900+ Nepali, Hindi & English songs with synced lyrics. Created by Anushrut Ghimire.",
    type: "website",
    siteName: "WUBZ",
    url: "https://nsangeet.app",
    images: ["/icons/icon-512.png"],
  },
  twitter: {
    card: "summary_large_image",
    title: "WUBZ | Music. Unlimited.",
    description:
      "A simple music player — 900+ Nepali, Hindi & English songs with synced lyrics. Created by Anushrut Ghimire.",
    images: ["/icons/icon-512.png"],
  },
  robots: {
    index: true,
    follow: true,
  },
  icons: {
    icon: "/icons/icon-192.png",
    apple: "/apple-touch-icon.png",
  },
  manifest: "/manifest.webmanifest",
  appleWebApp: {
    capable: true,
    statusBarStyle: "black-translucent",
    title: "WUBZ",
  },
  other: {
    author: "Anushrut Ghimire",
  },
};

export const viewport: Viewport = {
  themeColor: [
    { media: "(prefers-color-scheme: light)", color: "#ffffff" },
    { media: "(prefers-color-scheme: dark)", color: "#080b14" },
  ],
};

export default function RootLayout({ children }: LayoutProps<"/">) {
  return (
    // suppressHydrationWarning: browser extensions inject rtrvr-* / other
    // attributes onto <html> before React hydrates, which triggers a
    // dev-only hydration warning that is not an app bug.
    <html
      lang="ne"
      data-theme="auto"
      data-accent="lime"
      suppressHydrationWarning
      className={`${dmSans.variable} ${mukta.variable}`}
    >
      <body>
        <script dangerouslySetInnerHTML={{ __html: LOOK_SCRIPT }} />
        <script
          type="application/ld+json"
          dangerouslySetInnerHTML={{
            __html: JSON.stringify({
              "@context": "https://schema.org",
              "@type": "WebSite",
              name: "WUBZ",
              url: "https://nsangeet.app",
              description:
                "Simple web music player with 900+ Nepali, Hindi and English songs and synced lyrics. Created by Anushrut Ghimire.",
              inLanguage: "ne",
              author: {
                "@type": "Person",
                name: "Anushrut Ghimire",
                url: "https://www.anushrut.com.np/",
                description:
                  "Science student, independent researcher, AI systems and cybersecurity enthusiast from Nepal, and music producer known as Beatable Boxy.",
              },
              publisher: {
                "@type": "Person",
                name: "Anushrut Ghimire",
                url: "https://www.anushrut.com.np/",
              },
            }),
          }}
        />
        {children}
        <ServiceWorkerRegister />
      </body>
    </html>
  );
}
