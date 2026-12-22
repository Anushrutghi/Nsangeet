import MusicApp from "../components/MusicApp";
import { PAGES } from "../lib/pages";

export const dynamicParams = false; // any other address is a 404

export const generateStaticParams = () => PAGES.map((p) => ({ page: p.split("/").filter(Boolean) }));

export default async function Page({ params }: { params: Promise<{ page?: string[] }> }) {
  return <MusicApp path={`/${((await params).page ?? []).join("/")}`} />;
}
