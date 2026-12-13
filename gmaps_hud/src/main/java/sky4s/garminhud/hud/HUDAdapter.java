package sky4s.garminhud.hud;

import sky4s.garminhud.eOutAngle;
import sky4s.garminhud.eOutType;

public abstract class HUDAdapter implements HUDInterface {
    @Override
    public final boolean setCurrentTime(int nH, int nM) {
        return setTime(nH, nM, false, false, true, false);
    }

    @Override
    public final boolean setDirection(eOutAngle nDir) {
        return setDirection(nDir, eOutType.Lane, eOutAngle.AsDirection);
    }

}
