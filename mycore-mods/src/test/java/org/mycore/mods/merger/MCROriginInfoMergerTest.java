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

package org.mycore.mods.merger;

import org.junit.jupiter.api.Test;
import org.mycore.test.MyCoReTest;

@MyCoReTest
public class MCROriginInfoMergerTest {

    @Test
    public void testMerge() throws Exception {
        String a = "[mods:originInfo[mods:dateIssued='2017'][mods:publisher='Elsevier']]";
        String b = "[mods:originInfo[mods:dateIssued[@encoding='w3cdtf']='2017']"
            + "[mods:edition='4. Aufl.'][mods:place='Berlin']]";
        String e = "[mods:originInfo[mods:dateIssued[@encoding='w3cdtf']='2017']"
            + "[mods:publisher='Elsevier'][mods:edition='4. Aufl.'][mods:place='Berlin']]";
        MCRMergerTest.test(a, b, e);
    }

    @Test
    public void testDateOther() throws Exception {
        String a = "[mods:originInfo[mods:dateOther[@type='accepted']='2017']]";
        String b = "[mods:originInfo[mods:dateOther[@type='submitted']='2018']]";
        String e = "[mods:originInfo[mods:dateOther[@type='accepted']='2017']"
            + "[mods:dateOther[@type='submitted']='2018']]";
        MCRMergerTest.test(a, b, e);
    }

    @Test
    public void testDifferentEventTypes() throws Exception {
        String a = "[mods:originInfo[@eventType='publication'][mods:dateIssued='2017'][mods:publisher='Elsevier']]";
        String b = "[mods:originInfo[@eventType='online'][mods:dateIssued='2016']]";
        String e = a + b;
        MCRMergerTest.test(a, b, e);
    }

    @Test
    public void testSameEventType() throws Exception {
        String a = "[mods:originInfo[@eventType='publication'][mods:dateIssued='2017']]";
        String b = "[mods:originInfo[@eventType='publication'][mods:publisher='Elsevier']]";
        String e = "[mods:originInfo[@eventType='publication'][mods:dateIssued='2017'][mods:publisher='Elsevier']]";
        MCRMergerTest.test(a, b, e);
    }

    @Test
    public void testMissingEventTypeIsPublication() throws Exception {
        String a = "[mods:originInfo[mods:dateIssued='2017']]";
        String b = "[mods:originInfo[@eventType='publication'][mods:publisher='Elsevier']]"
            + "[mods:originInfo[@eventType='digitization'][mods:dateCaptured='2020']]";
        String e = "[mods:originInfo[mods:dateIssued='2017'][@eventType='publication'][mods:publisher='Elsevier']]"
            + "[mods:originInfo[@eventType='digitization'][mods:dateCaptured='2020']]";
        MCRMergerTest.test(a, b, e);
    }

    @Test
    public void testDateIssuedPoints() throws Exception {
        String a = "[mods:originInfo[mods:dateIssued[@point='start']='2019']]";
        String b = "[mods:originInfo[mods:dateIssued='2020'][mods:dateIssued[@point='end']='2021']]";
        String e = "[mods:originInfo[mods:dateIssued[@point='start']='2019']"
            + "[mods:dateIssued='2020'][mods:dateIssued[@point='end']='2021']]";
        MCRMergerTest.test(a, b, e);
    }

    @Test
    public void testDateOtherPoints() throws Exception {
        String a = "[mods:originInfo[mods:dateOther[@type='reviewed'][@point='start']='2017']]";
        String b = "[mods:originInfo[mods:dateOther[@type='reviewed'][@point='end']='2018']]";
        String e = "[mods:originInfo[mods:dateOther[@type='reviewed'][@point='start']='2017']"
            + "[mods:dateOther[@type='reviewed'][@point='end']='2018']]";
        MCRMergerTest.test(a, b, e);
    }
}
