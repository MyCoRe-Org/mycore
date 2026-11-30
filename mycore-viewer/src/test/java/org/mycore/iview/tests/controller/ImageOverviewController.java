/*
 * This file is part of ***  M y C o R e  ***
 * See https://www.mycore.de/ for details.
 *
 * MyCoRe is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * MyCoRe is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with MyCoRe.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.mycore.iview.tests.controller;

import java.util.Locale;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.openqa.selenium.By;
import org.openqa.selenium.ElementNotInteractableException;
import org.openqa.selenium.StaleElementReferenceException;
import org.openqa.selenium.WebDriver;

/**
 * @author Sebastian Röher (basti890)
 *
 */
public class ImageOverviewController extends SideBarController {

    public static final String IMAGE_OVERVIEW_SELECTOR = "imageOverview";

    private static final Logger LOGGER = LogManager.getLogger();

    /**
     * @param webdriver
     */
    public ImageOverviewController(WebDriver webdriver) {
        super(webdriver);
    }

    /**
     * builds xpath for and clicks the thumbnail of the image. The click is repeated until the image is marked as
     * selected, because a click on a thumbnail may get lost while the image overview is still being shown. The
     * thumbnail is clicked without an own wait, so the selection wait is the only one.
     * @param orderLabel
     */
    public void clickImageByOrder(String orderLabel) {
        String xpath = String.format(Locale.ROOT, "//div[@class=\"caption\" and contains(text(),\"%s\")]",
            orderLabel);
        waitUntil(orderLabel + " to be selected", () -> {
            try {
                if (isImageSelected(orderLabel)) {
                    return true;
                }
                getDriver().findElement(By.xpath(xpath)).click();
            } catch (StaleElementReferenceException | ElementNotInteractableException e) {
                LOGGER.debug("Selecting {} failed, retrying", orderLabel, e);
            }
            return false;
        });
    }

    /**
     * Waits until the image with the given <b>orderLabel</b> is marked as selected.
     */
    public void awaitImageSelected(String orderLabel) {
        waitUntil(orderLabel + " to be selected", () -> isImageSelected(orderLabel));
    }

    /**
     * checks if the Image is selected
     * 
     * @param orderLabel
     * @return true if the div of the Image has the class "selected"
     */
    public boolean isImageSelected(String orderLabel) {
        String xPath = String.format(Locale.ROOT, "//div[./div[@class=\"caption\" and contains(text(),\"%s\")]]",
            orderLabel);
        return assertAttributeByXpath(xPath, "class", "selected");
    }
}
