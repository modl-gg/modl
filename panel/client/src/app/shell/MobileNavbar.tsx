import { Link, useLocation } from 'wouter';
import { isNavPathActive } from '@/app/routes/nav-active';
import { cn } from '@/lib/utils';
import { SourceCodeLink } from '../SourceCodeLink';
import { usePanelNavItems, type PanelNavItem } from './use-panel-nav-items';

function NavItem({ item, isActive }: { readonly item: PanelNavItem; readonly isActive: boolean }) {
  return (
    <Link
      href={item.path}
      className={cn('flex flex-col items-center justify-center', isActive ? 'text-primary' : 'text-muted-foreground')}
      aria-current={isActive ? 'page' : undefined}
    >
      <div className="mb-0.5">{item.icon}</div>
      <span className="text-[10px]">{item.label}</span>
    </Link>
  );
}

const MobileNavbar = ({ showSourceLink }: { readonly showSourceLink: boolean }) => {
  const [location] = useLocation();
  const navItems = usePanelNavItems();

  return (
    <nav className="fixed bottom-0 left-0 right-0 z-50 border-t border-border bg-background pb-safe shadow-md">
      <div className="flex h-[var(--mobile-nav-height)] flex-col">
        <div className="grid h-16 shrink-0" style={{ gridTemplateColumns: `repeat(${String(navItems.length)}, minmax(0, 1fr))` }}>
          {navItems.map((item) => (
            <NavItem key={item.id} item={item} isActive={isNavPathActive(item.path, location)} />
          ))}
        </div>
        {showSourceLink && (
          <div className="flex flex-1 items-start justify-center">
            <SourceCodeLink />
          </div>
        )}
      </div>
    </nav>
  );
};

export default MobileNavbar;
