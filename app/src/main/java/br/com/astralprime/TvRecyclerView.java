package br.com.astralprime;

import android.content.Context;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.view.OneShotPreDrawListener;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;

/**
 * Lista preparada para o controle remoto: volta ao último item focado, não deixa o foco escapar pelas
 * pontas e não perde o item em foco enquanto rola.
 */
final class TvRecyclerView extends RecyclerView {

    private final boolean horizontal;
    private int lastFocusedPos = 0;
    private boolean allowUpExit = false;
    private boolean allowVerticalExit = false;

    TvRecyclerView(Context c, int orientation) {
        super(c);
        horizontal = orientation == HORIZONTAL;
        setLayoutManager(new LinearLayoutManager(c, orientation, false) {
            /**
             * Segurando a seta, o foco anda mais rápido que a rolagem. Se uma capa chega nessa hora e a lista se
             * refaz, o item em foco além da borda era descartado e o controle parava: este espaço o mantém.
             */
            @Override protected void calculateExtraLayoutSpace(@NonNull State state, @NonNull int[] extra) {
                super.calculateExtraLayoutSpace(state, extra);
                View item = getFocusedChild();
                if (item == null) return;
                int beyond = horizontal ? getDecoratedRight(item) - getWidth() + getPaddingRight()
                        : getDecoratedBottom(item) - getHeight() + getPaddingBottom();
                extra[1] = Math.max(extra[1], beyond);
            }
        });
        setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
        setItemAnimator(null);           // sem animações de troca: mais leve em TV Box
        setHasFixedSize(true);
        setItemViewCacheSize(12);
    }

    /** Permite sair da lista para cima (dos canais para os filtros). */
    void setAllowUpExit(boolean b) { allowUpExit = b; }
    /** Lista horizontal dentro de outra lista: cima e baixo saem para as linhas vizinhas. */
    void setAllowVerticalExit(boolean b) { allowVerticalExit = b; }
    int lastFocusedPosition() { return lastFocusedPos; }
    void setFocusMemory(int pos) { lastFocusedPos = Math.max(0, pos); }

    /** Rolagem curta: na duração padrão (0,4 s) o item em foco saía da tela ao segurar a seta. */
    @Override public void smoothScrollBy(int dx, int dy) { smoothScrollBy(dx, dy, null, 180); }

    @Override
    public void requestChildFocus(View child, View focused) {
        super.requestChildFocus(child, focused);
        int p = getChildAdapterPosition(child);
        if (p != NO_POSITION) lastFocusedPos = p;
    }

    @Override
    public void addFocusables(ArrayList<View> views, int direction, int focusableMode) {
        if (!hasFocus() && getLayoutManager() != null) {
            View v = getLayoutManager().findViewByPosition(lastFocusedPos);
            if (v == null && getChildCount() > 0) v = getChildAt(0);
            if (v != null && v.isFocusable() && v.getVisibility() == VISIBLE) {
                views.add(v);
                return;
            }
        }
        super.addFocusables(views, direction, focusableMode);
    }

    /** Nas pontas o foco fica onde está; só sai para o lado que a tela permite. */
    @Override
    public View focusSearch(View focused, int direction) {
        View next = super.focusSearch(focused, direction);
        if (next != null && isDescendant(next)) return next;
        switch (direction) {
            case FOCUS_UP: return allowVerticalExit || allowUpExit && next != null ? next : focused;
            case FOCUS_DOWN: return allowVerticalExit ? next : focused;
            case FOCUS_LEFT: return horizontal ? focused : next;
            case FOCUS_RIGHT: return focused;
            default: return next;
        }
    }

    private boolean isDescendant(View v) {
        View p = v;
        while (p != null) {
            if (p == this) return true;
            if (!(p.getParent() instanceof View)) return false;
            p = (View) p.getParent();
        }
        return false;
    }

    /** Pede foco no item da posição (rolando até ele se preciso). */
    void focusPosition(int pos) {
        if (getAdapter() == null || getAdapter().getItemCount() == 0) return;
        final int p = Math.max(0, Math.min(pos, getAdapter().getItemCount() - 1));
        lastFocusedPos = p;
        View v = getLayoutManager() == null || hasPendingAdapterUpdates() ? null : getLayoutManager().findViewByPosition(p);
        if (v != null) { v.requestFocus(); return; }
        scrollToPosition(p);
        OneShotPreDrawListener.add(this, () -> { // a linha nova só existe depois que a lista se refaz
            View w = getLayoutManager() != null ? getLayoutManager().findViewByPosition(p) : null;
            if (w != null) w.requestFocus(); else requestFocus();
        });
    }
}
