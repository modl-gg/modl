import { Button } from "@/components/ui/Button";
import { useLocation } from "wouter";
import { useTranslation } from 'react-i18next';
import { useHomePath } from "@/app/routes/use-home-path";
import { PANEL_HOME_PATH } from "@/lib/navigation/return-path";

export default function NotFound() {
  const { t } = useTranslation();
  const [, setLocation] = useLocation();
  const homePath = useHomePath();

  const handleReturnHome = () => {
    setLocation(window.location.pathname.startsWith(PANEL_HOME_PATH) ? PANEL_HOME_PATH : homePath);
  };

  return (
    <div className="min-h-screen w-full flex items-center justify-center bg-background p-4">
      <div className="flex flex-col items-center text-center gap-2">
        <h1 className="text-xl font-semibold">{t('pages.notFound.title')}</h1>
        <Button onClick={handleReturnHome} variant="secondary" className="mt-2">
          {t('pages.notFound.returnHome')}
        </Button>
      </div>
    </div>
  );
}
